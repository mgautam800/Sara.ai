package com.example.services

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.MainActivity
import com.example.core.automation.OverlayBounds
import com.example.core.automation.OverlayNodeCandidate
import com.example.core.automation.SwipeDir
import com.example.core.di.SaraRuntimeContainer
import com.example.diagnostics.SaraErrorLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class AccessibilityEditorAction {
    CLEAR_TEXT,
    SELECT_ALL,
    COPY,
    PASTE,
    SUBMIT_ENTER,
}

data class AccessibleUiElement(
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val className: String,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val bounds: Rect,
)

data class AccessibleScreenSnapshot(
    val packageName: String = "",
    val windowTitle: String = "",
    val isProtectedOrSecure: Boolean = false,
    val elements: List<AccessibleUiElement> = emptyList(),
    val capturedAt: Long = System.currentTimeMillis(),
) {
    fun findFirstMatching(query: String): AccessibleUiElement? {
        val needle = query.trim().lowercase()
        if (needle.isBlank()) return null
        return elements.firstOrNull { el ->
            el.text.lowercase().contains(needle) ||
                el.contentDescription.lowercase().contains(needle) ||
                el.viewId.lowercase().contains(needle)
        }
    }

    fun summaryLines(limit: Int = 12): List<String> =
        elements
            .filter { it.text.isNotBlank() || it.contentDescription.isNotBlank() }
            .take(limit)
            .map { el ->
                val label = el.text.ifBlank { el.contentDescription }
                val role = when {
                    el.editable -> "[Input]"
                    el.clickable -> "[Tap]"
                    else -> "[Text]"
                }
                "$role $label"
            }
}

class SaraAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var overlayManager: SaraAccessibilityOverlayManager? = null
    @Volatile
    private var lastSnapshotRefreshMs: Long = 0L

    private val container by lazy { SaraRuntimeContainer.getInstance(applicationContext) }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        container.overlayController.updateAccessibilityStatus(true, _activePackage.value)
        SaraErrorLogger.info(TAG, "SaraAccessibilityService connected.")

        overlayManager = SaraAccessibilityOverlayManager(
            context = this,
            onTriggerVoiceClick = { triggerVoiceControlFromOverlay() },
            onToggleMarkersClick = {
                val next = !container.overlayController.state.value.showNumberedMarkers
                container.overlayController.setShowNumberedMarkers(next)
                if (next) refreshActiveWindowSnapshot()
            },
            onStopTaskClick = {
                container.skydiveAutomationEngine.cancel()
                container.overlayController.clearTaskOverlay(clearMarkersToo = true)
            },
        )
        serviceScope.launch {
            container.overlayController.state.collect { overlayState ->
                overlayManager?.render(overlayState)
            }
        }
        refreshActiveWindowSnapshot()
    }

    private fun triggerVoiceControlFromOverlay() {
        val hasMic = container.permissionChecker.hasMicrophonePermission()
        if (hasMic) {
            val isRunning = container.serviceHealthMonitor.snapshot.value.serviceState == BackgroundServiceState.RUNNING_LISTENING
            val result = if (isRunning) {
                container.serviceManager.resumeListening()
            } else {
                container.serviceManager.startVoiceServiceFromForeground()
            }
            if (result is ServiceActionResult.Success) {
                container.overlayController.showGuidance("Listening... Say command", isTaskActive = false)
                return
            }
        }
        runCatching {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(EXTRA_START_VOICE_FROM_OVERLAY, true)
            }
            startActivity(intent)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isNotBlank() && pkg != packageName) {
            _activePackage.value = pkg
            container.overlayController.updateAccessibilityStatus(true, pkg)
        } else if (pkg.isNotBlank() && _activePackage.value.isBlank()) {
            _activePackage.value = pkg
            container.overlayController.updateAccessibilityStatus(true, pkg)
        }
        val now = System.currentTimeMillis()
        val isWindowChange = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val isContentChangeWithMarkers = event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            container.overlayController.state.value.showNumberedMarkers &&
            (now - lastSnapshotRefreshMs >= 250L)

        if (isWindowChange || isContentChangeWithMarkers) {
            if (isWindowChange) {
                val title = event.text.joinToString(" ").trim()
                if (title.isNotBlank()) {
                    _activeWindowTitle.value = title
                }
            }
            refreshActiveWindowSnapshot()
        }
    }

    override fun onInterrupt() {
        SaraErrorLogger.warn(TAG, "SaraAccessibilityService interrupted by system.")
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        container.overlayController.updateAccessibilityStatus(false, "")
        overlayManager?.detach()
        overlayManager = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun collectInspectableRoots(): List<AccessibilityNodeInfo> {
        val multiRoots = runCatching {
            windows.orEmpty()
                .filter { win ->
                    win.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY &&
                        win.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD
                }
                .mapNotNull { it.root }
        }.getOrDefault(emptyList())
        if (multiRoots.isNotEmpty()) return multiRoots
        return listOfNotNull(runCatching { rootInActiveWindow }.getOrNull())
    }

    fun refreshActiveWindowSnapshot(): AccessibleScreenSnapshot {
        lastSnapshotRefreshMs = System.currentTimeMillis()
        val roots = collectInspectableRoots()
        if (roots.isEmpty()) {
            return AccessibleScreenSnapshot(
                packageName = _activePackage.value,
                windowTitle = _activeWindowTitle.value,
            )
        }
        val pkg = roots.firstOrNull()?.packageName?.toString().orEmpty().ifBlank { _activePackage.value }
        val collected = mutableListOf<AccessibleUiElement>()
        var detectedSecure = false

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 20 || collected.size >= 160) return
            if (node.isPassword) {
                detectedSecure = true
                return
            }
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            val txt = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val viewId = node.viewIdResourceName.orEmpty()
            if ((txt.isNotBlank() || desc.isNotBlank() || node.isEditable || node.isClickable) && !bounds.isEmpty) {
                collected.add(
                    AccessibleUiElement(
                        text = txt,
                        contentDescription = desc,
                        viewId = viewId,
                        className = node.className?.toString().orEmpty(),
                        clickable = node.isClickable,
                        editable = node.isEditable,
                        scrollable = node.isScrollable,
                        bounds = bounds,
                    ),
                )
            }
            for (i in 0 until node.childCount) {
                traverse(node.getChild(i), depth + 1)
            }
        }

        roots.forEach { traverse(it, 0) }
        val snapshot = AccessibleScreenSnapshot(
            packageName = pkg,
            windowTitle = _activeWindowTitle.value,
            isProtectedOrSecure = detectedSecure,
            elements = collected,
        )
        _latestSnapshot.value = snapshot
        container.overlayController.updateMarkersFromNodes(
            nodes = collected.map { el ->
                OverlayNodeCandidate(
                    label = el.text.ifBlank { el.contentDescription },
                    bounds = OverlayBounds(el.bounds.left, el.bounds.top, el.bounds.right, el.bounds.bottom),
                    clickable = el.clickable,
                    editable = el.editable,
                )
            },
            isSecuredWindow = detectedSecure,
        )
        return snapshot
    }

    private fun findNodeByQuery(query: String): AccessibilityNodeInfo? {
        val roots = collectInspectableRoots()
        val needle = query.trim().lowercase()
        if (roots.isEmpty() || needle.isBlank()) return null

        var exactMatch: AccessibilityNodeInfo? = null
        var partialMatch: AccessibilityNodeInfo? = null

        fun search(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 20 || node.isPassword || exactMatch != null) return
            val txt = node.text?.toString()?.trim()?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            if (txt == needle || desc == needle) {
                exactMatch = node
                return
            }
            if (partialMatch == null && (txt.contains(needle) || desc.contains(needle) || id.contains(needle))) {
                partialMatch = node
            }
            for (i in 0 until node.childCount) {
                search(node.getChild(i), depth + 1)
            }
        }

        roots.forEach { search(it, 0) }
        return exactMatch ?: partialMatch
    }

    fun tapNodeByQuery(query: String): Boolean {
        val target = findNodeByQuery(query) ?: return false
        var clickableNode: AccessibilityNodeInfo? = target
        while (clickableNode != null && !clickableNode.isClickable) {
            clickableNode = clickableNode.parent
        }
        return if (clickableNode != null && clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            true
        } else {
            val rect = Rect()
            target.getBoundsInScreen(rect)
            if (!rect.isEmpty) {
                dispatchTapSync(rect.exactCenterX(), rect.exactCenterY())
            } else {
                false
            }
        }
    }

    suspend fun longPressNodeByQuery(query: String): Boolean {
        val target = findNodeByQuery(query) ?: return false
        var clickableNode: AccessibilityNodeInfo? = target
        while (clickableNode != null && !clickableNode.isLongClickable) {
            clickableNode = clickableNode.parent
        }
        if (clickableNode != null && clickableNode.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) {
            return true
        }
        val rect = Rect()
        target.getBoundsInScreen(rect)
        return if (!rect.isEmpty) {
            performLongPressGesture(rect.exactCenterX(), rect.exactCenterY())
        } else {
            false
        }
    }

    suspend fun doubleTapNodeByQuery(query: String?): Boolean {
        if (!query.isNullOrBlank()) {
            val target = findNodeByQuery(query) ?: return false
            val rect = Rect()
            target.getBoundsInScreen(rect)
            if (!rect.isEmpty) {
                return performDoubleTapGesture(rect.exactCenterX(), rect.exactCenterY())
            }
            return false
        }
        val dm = resources.displayMetrics
        return performDoubleTapGesture(dm.widthPixels * 0.5f, dm.heightPixels * 0.5f)
    }

    fun enterTextInEditableField(
        text: String,
        targetFieldHint: String? = null,
        submit: Boolean = true,
    ): Boolean {
        val roots = collectInspectableRoots()
        if (roots.isEmpty()) return false

        fun findEditable(node: AccessibilityNodeInfo?, depth: Int, hintNeedle: String?): AccessibilityNodeInfo? {
            if (node == null || depth > 20 || node.isPassword) return null
            if (node.isEditable) {
                if (hintNeedle.isNullOrBlank()) return node
                val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString().orEmpty() else ""
                val txt = node.text?.toString().orEmpty()
                val desc = node.contentDescription?.toString().orEmpty()
                val id = node.viewIdResourceName.orEmpty()
                if (listOf(hint, txt, desc, id).any { it.contains(hintNeedle, ignoreCase = true) }) {
                    return node
                }
            }
            for (i in 0 until node.childCount) {
                val found = findEditable(node.getChild(i), depth + 1, hintNeedle)
                if (found != null) return found
            }
            return null
        }

        val focusedInput = roots.firstNotNullOfOrNull { root ->
            root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { !it.isPassword && it.isEditable }
        }
        val hintMatch = if (!targetFieldHint.isNullOrBlank()) {
            roots.firstNotNullOfOrNull { findEditable(it, 0, targetFieldHint) }
        } else {
            null
        }
        val inputNode = hintMatch
            ?: focusedInput
            ?: roots.firstNotNullOfOrNull { findEditable(it, 0, null) }
            ?: return false

        inputNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        inputNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val setOk = inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (setOk && submit) {
            inputNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return setOk
    }

    fun performEditorCommand(action: AccessibilityEditorAction): Boolean {
        val roots = collectInspectableRoots()
        if (roots.isEmpty()) return false

        fun findAnyEditable(node: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
            if (node == null || depth > 20 || node.isPassword) return null
            if (node.isEditable) return node
            for (i in 0 until node.childCount) {
                val found = findAnyEditable(node.getChild(i), depth + 1)
                if (found != null) return found
            }
            return null
        }

        val node = roots.firstNotNullOfOrNull { root ->
            root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { !it.isPassword }
        } ?: roots.firstNotNullOfOrNull { findAnyEditable(it, 0) }
            ?: return false

        return when (action) {
            AccessibilityEditorAction.CLEAR_TEXT -> {
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }
            AccessibilityEditorAction.SELECT_ALL -> {
                val len = node.text?.length ?: 0
                val args = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, len)
                }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
            }
            AccessibilityEditorAction.COPY -> node.performAction(AccessibilityNodeInfo.ACTION_COPY)
            AccessibilityEditorAction.PASTE -> node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            AccessibilityEditorAction.SUBMIT_ENTER ->
                node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
    }

    fun performScroll(forward: Boolean = true): Boolean {
        val roots = collectInspectableRoots()
        if (roots.isEmpty()) return false
        fun findScrollable(node: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
            if (node == null || depth > 20) return null
            if (node.isScrollable) return node
            for (i in 0 until node.childCount) {
                val found = findScrollable(node.getChild(i), depth + 1)
                if (found != null) return found
            }
            return null
        }
        val scrollable = roots.firstNotNullOfOrNull { findScrollable(it, 0) } ?: return false
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        return scrollable.performAction(action)
    }

    suspend fun scrollToEdge(toBottom: Boolean): Boolean {
        var movedAny = false
        repeat(4) {
            if (performScroll(forward = toBottom)) {
                movedAny = true
                delay(180L)
            } else {
                return movedAny
            }
        }
        return movedAny
    }

    suspend fun tapAtOverlayBounds(bounds: OverlayBounds): Boolean {
        if (!bounds.isValid) return false
        return performTapGesture(bounds.centerX, bounds.centerY)
    }

    suspend fun longPressAtOverlayBounds(bounds: OverlayBounds): Boolean {
        if (!bounds.isValid) return false
        return performLongPressGesture(bounds.centerX, bounds.centerY)
    }

    suspend fun performDirectionalSwipe(direction: SwipeDir): Boolean {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat().coerceAtLeast(320f)
        val h = dm.heightPixels.toFloat().coerceAtLeast(480f)
        return when (direction) {
            SwipeDir.LEFT -> performSwipeGesture(w * 0.82f, h * 0.5f, w * 0.18f, h * 0.5f)
            SwipeDir.RIGHT -> performSwipeGesture(w * 0.18f, h * 0.5f, w * 0.82f, h * 0.5f)
            SwipeDir.UP -> performSwipeGesture(w * 0.5f, h * 0.72f, w * 0.5f, h * 0.25f)
            SwipeDir.DOWN -> performSwipeGesture(w * 0.5f, h * 0.28f, w * 0.5f, h * 0.76f)
        }
    }

    suspend fun performTapGesture(x: Float, y: Float): Boolean =
        dispatchStrokeGesture(x, y, x, y, durationMs = 80L)

    suspend fun performDoubleTapGesture(x: Float, y: Float): Boolean {
        val first = dispatchStrokeGesture(x, y, x, y, durationMs = 60L)
        if (!first) return false
        delay(80L)
        return dispatchStrokeGesture(x, y, x, y, durationMs = 60L)
    }

    suspend fun performLongPressGesture(x: Float, y: Float): Boolean =
        dispatchStrokeGesture(x, y, x, y, durationMs = 650L)

    suspend fun performSwipeGesture(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 320L,
    ): Boolean = dispatchStrokeGesture(startX, startY, endX, endY, durationMs)

    fun performBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun performHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun performRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    fun performNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    fun performQuickSettings(): Boolean = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

    fun performPowerDialog(): Boolean = performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)

    fun performLockScreen(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } else {
            false
        }

    fun performTakeSystemScreenshot(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
        } else {
            false
        }

    fun performAllAppsDrawer(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            performGlobalAction(GLOBAL_ACTION_ACCESSIBILITY_ALL_APPS)
        } else {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }

    @Suppress("DEPRECATION")
    fun performToggleSplitScreen(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
        } else {
            false
        }

    suspend fun tapCameraShutterButton(): Boolean {
        val root = rootInActiveWindow
        val dm = resources.displayMetrics
        val screenW = dm.widthPixels.toFloat().coerceAtLeast(320f)
        val screenH = dm.heightPixels.toFloat().coerceAtLeast(480f)

        val shutterQueries = listOf(
            "shutter_button",
            "shutter",
            "camera_shutter",
            "take photo",
            "take picture",
            "capture_button",
            "capture photo",
            "btn_shutter",
            "photo_shutter",
        )

        if (root != null) {
            // Tier 1: Look for semantic shutter node in Accessibility tree (prefer bottom half)
            val candidates = mutableListOf<AccessibilityNodeInfo>()
            fun collect(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || depth > 18 || node.isPassword) return
                val txt = node.text?.toString()?.lowercase().orEmpty()
                val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
                val id = node.viewIdResourceName?.lowercase().orEmpty()
                if (shutterQueries.any { q -> txt.contains(q) || desc.contains(q) || id.contains(q) }) {
                    candidates.add(node)
                }
                for (i in 0 until node.childCount) {
                    collect(node.getChild(i), depth + 1)
                }
            }
            collect(root, 0)

            val bestSemantic = candidates.firstOrNull { node ->
                val r = Rect()
                node.getBoundsInScreen(r)
                !r.isEmpty && r.centerY() > screenH * 0.45f
            } ?: candidates.firstOrNull()

            if (bestSemantic != null) {
                var clickable: AccessibilityNodeInfo? = bestSemantic
                while (clickable != null && !clickable.isClickable) {
                    clickable = clickable.parent
                }
                if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                val rect = Rect()
                bestSemantic.getBoundsInScreen(rect)
                if (!rect.isEmpty && performTapGesture(rect.exactCenterX(), rect.exactCenterY())) {
                    return true
                }
            }

            // Tier 2: Clickable centered node in bottom shutter zone (y in 68%..93%, x in 34%..66%)
            val zoneCandidates = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
            fun collectZone(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || depth > 18 || node.isPassword) return
                if (node.isClickable) {
                    val r = Rect()
                    node.getBoundsInScreen(r)
                    if (!r.isEmpty &&
                        r.exactCenterY() in (screenH * 0.68f)..(screenH * 0.93f) &&
                        r.exactCenterX() in (screenW * 0.34f)..(screenW * 0.66f)
                    ) {
                        zoneCandidates.add(node to r)
                    }
                }
                for (i in 0 until node.childCount) {
                    collectZone(node.getChild(i), depth + 1)
                }
            }
            collectZone(root, 0)
            val centerTarget = zoneCandidates.minByOrNull { (_, r) ->
                kotlin.math.abs(r.exactCenterX() - screenW * 0.5f)
            }
            if (centerTarget != null) {
                if (centerTarget.first.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                if (performTapGesture(centerTarget.second.exactCenterX(), centerTarget.second.exactCenterY())) {
                    return true
                }
            }
        }

        // Tier 3: Standard Android bottom-center camera shutter gesture tap
        return performTapGesture(screenW * 0.50f, screenH * 0.84f)
    }

    private fun dispatchTapSync(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 80L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private suspend fun dispatchStrokeGesture(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long,
    ): Boolean {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
            .build()
        val deferred = CompletableDeferred<Boolean>()
        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    deferred.complete(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    deferred.complete(false)
                }
            },
            null,
        )
        if (!dispatched) return false
        return withTimeoutOrNull(2500L) { deferred.await() } ?: false
    }

    companion object {
        private const val TAG = "SaraAccessibility"
        const val EXTRA_START_VOICE_FROM_OVERLAY = "com.example.EXTRA_START_VOICE_FROM_OVERLAY"

        @Volatile
        var instance: SaraAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _activePackage = MutableStateFlow("")
        val activePackage: StateFlow<String> = _activePackage.asStateFlow()

        private val _activeWindowTitle = MutableStateFlow("")
        val activeWindowTitle: StateFlow<String> = _activeWindowTitle.asStateFlow()

        private val _latestSnapshot = MutableStateFlow(AccessibleScreenSnapshot())
        val latestSnapshot: StateFlow<AccessibleScreenSnapshot> = _latestSnapshot.asStateFlow()
    }
}
