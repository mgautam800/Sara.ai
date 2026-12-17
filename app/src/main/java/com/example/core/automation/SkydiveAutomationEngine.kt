package com.example.core.automation

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.core.ai.OnlineAiProvider
import com.example.core.engine.ExecutionHistory
import com.example.core.model.AgentId
import com.example.core.model.EffectiveRunMode
import com.example.core.model.LanguageMode
import com.example.diagnostics.SaraErrorLogger
import com.example.services.AccessibleScreenSnapshot
import com.example.services.SaraAccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import java.util.Locale

data class SkydiveExecutionOutcome(
    val agentId: AgentId,
    val message: String,
    val isError: Boolean,
)

class SkydiveAutomationEngine(
    private val appContext: Context,
    private val planner: SkydiveActionPlanner,
    private val executionHistory: ExecutionHistory,
    private val onlineAiProvider: OnlineAiProvider? = null,
    private val overlayController: SaraOverlayController? = null,
) {
    private val _taskState = MutableStateFlow(AutomationTaskState())
    val taskState: StateFlow<AutomationTaskState> = _taskState.asStateFlow()

    private val _pendingApprovalPrompt = MutableStateFlow<String?>(null)
    val pendingApprovalPrompt: StateFlow<String?> = _pendingApprovalPrompt.asStateFlow()

    @Volatile
    private var sessionContext: SkydiveSessionContext = SkydiveSessionContext()

    @Volatile
    private var pausedFlag: Boolean = false

    @Volatile
    private var cancelledFlag: Boolean = false

    @Volatile
    private var pendingApprovalDeferred: CompletableDeferred<Boolean>? = null

    fun tryPlan(
        rawCommand: String,
        prefs: SecurityApprovalPreferences,
    ): SkydivePlan? = planner.tryPlan(rawCommand, prefs, sessionContext)

    fun pause() {
        pausedFlag = true
        val cur = _taskState.value
        if (!cur.isRunning) return
        _taskState.value = cur.copy(
            isPaused = true,
            currentAction = "Paused by user",
            steps = cur.steps.map { if (it.status == StepStatus.RUNNING) it.copy(status = StepStatus.PAUSED) else it },
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun resume() {
        pausedFlag = false
        val cur = _taskState.value
        if (!cur.isPaused) return
        _taskState.value = cur.copy(
            isPaused = false,
            currentAction = "Resumed",
            steps = cur.steps.map { if (it.status == StepStatus.PAUSED) it.copy(status = StepStatus.RUNNING) else it },
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun cancel() {
        cancelledFlag = true
        pausedFlag = false
        pendingApprovalDeferred?.complete(false)
        pendingApprovalDeferred = null
        _pendingApprovalPrompt.value = null
        overlayController?.clearTaskOverlay()
        val cur = _taskState.value
        _taskState.value = cur.copy(
            isRunning = false,
            isPaused = false,
            isCancelled = true,
            currentAction = "Cancelled",
            steps = cur.steps.map {
                if (it.status == StepStatus.RUNNING || it.status == StepStatus.PENDING ||
                    it.status == StepStatus.PAUSED || it.status == StepStatus.WAITING_APPROVAL
                ) {
                    it.copy(status = StepStatus.CANCELLED)
                } else {
                    it
                }
            },
            errorDetails = "Cancelled by user",
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun approvePendingStep() {
        pendingApprovalDeferred?.complete(true)
        pendingApprovalDeferred = null
        _pendingApprovalPrompt.value = null
    }

    fun rejectPendingStep() {
        pendingApprovalDeferred?.complete(false)
        pendingApprovalDeferred = null
        _pendingApprovalPrompt.value = null
    }

    suspend fun executePlan(
        plan: SkydivePlan,
        effectiveRunMode: EffectiveRunMode,
        languageMode: LanguageMode,
        allowCloudScreenUpload: Boolean,
    ): SkydiveExecutionOutcome {
        pausedFlag = false
        cancelledFlag = false
        _pendingApprovalPrompt.value = null

        val uiSteps = plan.steps.mapIndexed { idx, spec ->
            TaskStep(
                index = idx + 1,
                label = spec.label,
                targetApp = spec.targetApp,
                status = StepStatus.PENDING,
            )
        }.toMutableList()

        _taskState.value = AutomationTaskState(
            taskId = plan.taskId,
            instruction = plan.rawInstruction,
            currentApp = plan.targetAppName,
            currentAction = "Starting ${plan.steps.size}-step workflow",
            steps = uiSteps.toList(),
            isRunning = true,
            updatedAt = System.currentTimeMillis(),
        )
        overlayController?.showGuidance(
            banner = "Starting: ${plan.rawInstruction.take(36)}",
            voiceInstruction = plan.rawInstruction,
            isTaskActive = true,
        )

        var launchedWithDeepLink = false
        var summaryNotes: String? = null

        try {
            for (i in plan.steps.indices) {
                awaitIfPaused()
                if (cancelledFlag) {
                    return finishCancelled(plan, uiSteps)
                }

                val spec = plan.steps[i]
                uiSteps[i] = uiSteps[i].copy(status = StepStatus.RUNNING)
                _taskState.value = _taskState.value.copy(
                    currentApp = spec.targetApp,
                    currentAction = spec.label,
                    steps = uiSteps.toList(),
                    updatedAt = System.currentTimeMillis(),
                )

                val accessibility = SaraAccessibilityService.instance
                if (spec.requiresAccessibility && accessibility == null) {
                    val remainingError = if (launchedWithDeepLink) {
                        "${plan.targetAppName} search/view Android Intent se open kar diya gaya hai. Screen par automatic tap aur UI node verification ke liye Settings -> Permissions Dashboard -> Accessibility Service enable karein."
                    } else {
                        "Accessibility Service disabled hai. '${spec.label}' execute karne ke liye Settings -> Permissions Dashboard -> Open Accessibility Settings mein SARA ko enable karein."
                    }
                    uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED, detail = "Accessibility disabled")
                    _taskState.value = _taskState.value.copy(
                        steps = uiSteps.toList(),
                        verificationResult = if (launchedWithDeepLink) "Partial (App/Search opened, Accessibility off)" else "Accessibility permission required",
                        errorDetails = remainingError,
                        isRunning = false,
                        updatedAt = System.currentTimeMillis(),
                    )
                    sessionContext = plan.nextContext
                    executionHistory.recordExecution(
                        command = plan.rawInstruction,
                        intentType = "SKYDIVE_${plan.agentId.name}",
                        agentId = plan.agentId,
                        success = launchedWithDeepLink,
                        resultMessage = remainingError,
                    )
                    return SkydiveExecutionOutcome(
                        agentId = plan.agentId,
                        message = remainingError,
                        isError = !launchedWithDeepLink,
                    )
                }

                when (val action = spec.action) {
                    is PlannedStepAction.SensitiveApprovalCheckpoint -> {
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.WAITING_APPROVAL)
                        _pendingApprovalPrompt.value = action.promptMessage
                        _taskState.value = _taskState.value.copy(
                            currentAction = "Waiting for user approval (${action.category})",
                            steps = uiSteps.toList(),
                            updatedAt = System.currentTimeMillis(),
                        )
                        val deferred = CompletableDeferred<Boolean>()
                        pendingApprovalDeferred = deferred
                        val approved = deferred.await()
                        _pendingApprovalPrompt.value = null
                        if (!approved || cancelledFlag) {
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.CANCELLED)
                            val msg = "${action.category} action user confirmation na milne par safely cancel kar diya gaya."
                            _taskState.value = _taskState.value.copy(
                                steps = uiSteps.toList(),
                                isRunning = false,
                                isCancelled = true,
                                errorDetails = msg,
                                updatedAt = System.currentTimeMillis(),
                            )
                            executionHistory.recordExecution(plan.rawInstruction, "SKYDIVE_GATE", AgentId.SECURITY, false, msg)
                            return SkydiveExecutionOutcome(AgentId.SECURITY, msg, isError = true)
                        }
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                    }

                    is PlannedStepAction.OpenAppOrUri -> {
                        val opened = openAppOrFallback(
                            action = action,
                            preferFallbackUri = accessibility == null && !action.fallbackUri.isNullOrBlank(),
                        )
                        if (!opened.first) {
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED, detail = opened.second)
                            _taskState.value = _taskState.value.copy(
                                steps = uiSteps.toList(),
                                isRunning = false,
                                verificationResult = "App launch failed",
                                errorDetails = opened.second,
                                updatedAt = System.currentTimeMillis(),
                            )
                            executionHistory.recordExecution(plan.rawInstruction, "SKYDIVE_LAUNCH", plan.agentId, false, opened.second)
                            return SkydiveExecutionOutcome(plan.agentId, opened.second, isError = true)
                        }
                        launchedWithDeepLink = opened.third
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED, detail = opened.second)
                    }

                    is PlannedStepAction.WaitForUi -> {
                        val startedAt = System.currentTimeMillis()
                        val deadline = startedAt + action.millis
                        while (System.currentTimeMillis() < deadline && !cancelledFlag) {
                            awaitIfPaused()
                            delay(110L)
                            val svc = SaraAccessibilityService.instance
                            if (svc != null) {
                                val snap = svc.refreshActiveWindowSnapshot()
                                val elapsed = System.currentTimeMillis() - startedAt
                                val pkgMatches = if (!action.expectedPackage.isNullOrBlank()) {
                                    snap.packageName == action.expectedPackage && snap.elements.isNotEmpty()
                                } else {
                                    elapsed >= 350L &&
                                        snap.packageName.isNotBlank() &&
                                        snap.packageName != appContext.packageName &&
                                        snap.elements.isNotEmpty()
                                }
                                if (pkgMatches) {
                                    break
                                }
                            }
                        }
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                    }

                    is PlannedStepAction.TapElement -> {
                        val svc = accessibility!!
                        val snap = svc.refreshActiveWindowSnapshot()
                        if (snap.isProtectedOrSecure) {
                            val secMsg = "Protected/password screen detect hui — security policy ke tahat SARA ne automation rok diya."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED, detail = "Secure window")
                            _taskState.value = _taskState.value.copy(
                                steps = uiSteps.toList(),
                                isRunning = false,
                                errorDetails = secMsg,
                            )
                            overlayController?.clearTaskOverlay()
                            return SkydiveExecutionOutcome(AgentId.SECURITY, secMsg, isError = true)
                        }

                        val matchedElement = action.queries.firstNotNullOfOrNull { q -> snap.findFirstMatching(q) }
                        if (matchedElement != null) {
                            overlayController?.showTargetHighlight(
                                bounds = OverlayBounds(
                                    matchedElement.bounds.left,
                                    matchedElement.bounds.top,
                                    matchedElement.bounds.right,
                                    matchedElement.bounds.bottom,
                                ),
                                label = matchedElement.text.ifBlank { matchedElement.contentDescription },
                                stepInstruction = spec.label,
                            )
                            delay(140L)
                        } else {
                            overlayController?.showGuidance(spec.label, isTaskActive = true)
                        }

                        var tapped = action.queries.any { q -> svc.tapNodeByQuery(q) }
                        if (!tapped && action.fallbackFirstContentCard) {
                            val fallbackCandidate = findFirstContentCardLabel(snap)
                            if (!fallbackCandidate.isNullOrBlank()) {
                                snap.findFirstMatching(fallbackCandidate)?.let { el ->
                                    overlayController?.showTargetHighlight(
                                        bounds = OverlayBounds(el.bounds.left, el.bounds.top, el.bounds.right, el.bounds.bottom),
                                        label = fallbackCandidate,
                                        stepInstruction = spec.label,
                                    )
                                    delay(140L)
                                }
                                tapped = svc.tapNodeByQuery(fallbackCandidate)
                            }
                        }
                        var selfRecovered = false
                        if (!tapped) {
                            delay(250L)
                            svc.refreshActiveWindowSnapshot()
                            tapped = action.queries.any { q -> svc.tapNodeByQuery(q) }
                        }
                        if (!tapped) {
                            // Self-Healing Attempt: scroll forward to reveal off-screen UI targets and retry
                            overlayController?.showGuidance("Self-Healing: Scrolling & refreshing UI...", isTaskActive = true)
                            if (svc.performScroll(forward = true)) {
                                delay(300L)
                                val refreshed = svc.refreshActiveWindowSnapshot()
                                val recoveredEl = action.queries.firstNotNullOfOrNull { q -> refreshed.findFirstMatching(q) }
                                if (recoveredEl != null) {
                                    overlayController?.showTargetHighlight(
                                        bounds = OverlayBounds(
                                            recoveredEl.bounds.left,
                                            recoveredEl.bounds.top,
                                            recoveredEl.bounds.right,
                                            recoveredEl.bounds.bottom,
                                        ),
                                        label = recoveredEl.text.ifBlank { recoveredEl.contentDescription },
                                        stepInstruction = "Self-Healed: ${spec.label}",
                                    )
                                    delay(140L)
                                }
                                tapped = action.queries.any { q -> svc.tapNodeByQuery(q) }
                                if (tapped) {
                                    selfRecovered = true
                                    SaraErrorLogger.info("SelfHeal", "Auto-recovered tap for '${spec.label}' via scroll & refresh in ${refreshed.packageName}.")
                                }
                            }
                        }
                        if (!tapped) {
                            val err = "Screen par '${spec.label}' ke matching UI element nahi mila (App: ${snap.packageName.ifBlank { plan.targetAppName }})."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED, detail = "Element not found")
                            _taskState.value = _taskState.value.copy(
                                steps = uiSteps.toList(),
                                isRunning = false,
                                verificationResult = "Element verification failed",
                                errorDetails = err,
                                updatedAt = System.currentTimeMillis(),
                            )
                            overlayController?.clearTaskOverlay()
                            executionHistory.recordExecution(plan.rawInstruction, "SKYDIVE_TAP", plan.agentId, false, err)
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        delay(280L)
                        svc.refreshActiveWindowSnapshot()
                        uiSteps[i] = uiSteps[i].copy(
                            status = StepStatus.COMPLETED,
                            detail = if (selfRecovered) "Auto-recovered via scroll & refresh" else "",
                        )
                    }

                    is PlannedStepAction.LongPressElement -> {
                        val svc = accessibility!!
                        val snap = svc.refreshActiveWindowSnapshot()
                        if (snap.isProtectedOrSecure) {
                            val secMsg = "Protected/password screen detect hui — automation rok diya."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED, detail = "Secure window")
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = secMsg)
                            overlayController?.clearTaskOverlay()
                            return SkydiveExecutionOutcome(AgentId.SECURITY, secMsg, isError = true)
                        }
                        val ok = action.queries.any { q -> svc.longPressNodeByQuery(q) }
                        if (!ok) {
                            val err = "Screen par '${spec.label}' long-press target nahi mila."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            overlayController?.clearTaskOverlay()
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        delay(300L)
                        svc.refreshActiveWindowSnapshot()
                        summaryNotes = "${spec.label} complete."
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                    }

                    is PlannedStepAction.DoubleTapElement -> {
                        val svc = accessibility!!
                        val ok = svc.doubleTapNodeByQuery(action.query)
                        if (!ok) {
                            val err = "Double tap target '${action.query ?: "screen"}' nahi mila."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            overlayController?.clearTaskOverlay()
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        delay(260L)
                        svc.refreshActiveWindowSnapshot()
                        summaryNotes = if (action.query != null) "'${action.query}' double-tap kar diya gaya." else "Screen par double-tap kar diya gaya."
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                    }

                    is PlannedStepAction.EnterTextAndSubmit -> {
                        val svc = accessibility!!
                        val snap = svc.refreshActiveWindowSnapshot()
                        if (snap.isProtectedOrSecure) {
                            val secMsg = "Password/sensitive input field detect hua — SARA kabhi password fields mein auto-type nahi karti."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = secMsg)
                            return SkydiveExecutionOutcome(AgentId.SECURITY, secMsg, isError = true)
                        }
                        var typed = svc.enterTextInEditableField(action.text, action.fieldHint, action.submit)
                        if (!typed) {
                            delay(450L)
                            typed = svc.enterTextInEditableField(action.text, action.fieldHint, action.submit)
                        }
                        if (!typed) {
                            val err = "Active window par editable search/input field nahi mila."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(
                                steps = uiSteps.toList(),
                                isRunning = false,
                                verificationResult = "Text input failed",
                                errorDetails = err,
                            )
                            executionHistory.recordExecution(plan.rawInstruction, "SKYDIVE_INPUT", plan.agentId, false, err)
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        delay(500L)
                        svc.refreshActiveWindowSnapshot()
                        summaryNotes = "\"${action.text}\" likh diya gaya."
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                    }

                    is PlannedStepAction.EditorCommand -> {
                        val svc = accessibility!!
                        val ok = svc.performEditorCommand(action.action)
                        if (!ok) {
                            val err = "Active text field par ${action.action.name.lowercase(Locale.ROOT)} execute nahi ho paya."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        delay(200L)
                        svc.refreshActiveWindowSnapshot()
                        summaryNotes = "${action.action.name.lowercase(Locale.ROOT).replace('_', ' ')} complete."
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                    }

                    is PlannedStepAction.ScrollDirection -> {
                        val svc = accessibility!!
                        val ok = svc.performScroll(action.forward)
                        if (!ok) {
                            val err = "Current screen par scrollable container nahi mila."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        delay(350L)
                        svc.refreshActiveWindowSnapshot()
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                    }

                    is PlannedStepAction.ScrollToEdge -> {
                        val svc = accessibility!!
                        val ok = svc.scrollToEdge(action.toBottom)
                        if (!ok) {
                            val err = "Current screen par scroll container nahi mila."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        svc.refreshActiveWindowSnapshot()
                        summaryNotes = if (action.toBottom) "Page ke bottom tak scroll kar diya gaya." else "Page ke top tak scroll kar diya gaya."
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                    }

                    is PlannedStepAction.GlobalNavAction -> {
                        val svc = accessibility
                        val ok = when (action.actionType) {
                            GlobalActionType.BACK -> svc?.performBack() == true
                            GlobalActionType.HOME -> (svc?.performHome() == true) || launchHomeLauncherFallback()
                            GlobalActionType.RECENTS -> svc?.performRecents() == true
                            GlobalActionType.NOTIFICATIONS -> svc?.performNotifications() == true
                            GlobalActionType.QUICK_SETTINGS -> svc?.performQuickSettings() == true
                            GlobalActionType.ALL_APPS -> svc?.performAllAppsDrawer() == true
                            GlobalActionType.SPLIT_SCREEN -> svc?.performToggleSplitScreen() == true
                            GlobalActionType.POWER_MENU -> svc?.performPowerDialog() == true
                            GlobalActionType.LOCK_SCREEN -> svc?.performLockScreen() == true
                            GlobalActionType.TAKE_SCREENSHOT -> svc?.performTakeSystemScreenshot() == true
                        }
                        if (!ok) {
                            val err = "System ${action.actionType.name} action is device/OS par execute nahi ho paya."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        delay(250L)
                        svc?.refreshActiveWindowSnapshot()
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                    }

                    is PlannedStepAction.ClickCameraShutter -> {
                        val svc = accessibility!!
                        val snap = svc.refreshActiveWindowSnapshot()
                        overlayController?.showGuidance("Clicking Camera Shutter...", isTaskActive = true)
                        val clicked = svc.tapCameraShutterButton()
                        if (!clicked) {
                            val err = "Camera shutter button tap nahi ho paya (App: ${snap.packageName.ifBlank { "Camera" }})."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED, detail = "Shutter tap failed")
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            overlayController?.clearTaskOverlay()
                            executionHistory.recordExecution(plan.rawInstruction, "SKYDIVE_CAMERA_CLICK", plan.agentId, false, err)
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        delay(300L)
                        svc.refreshActiveWindowSnapshot()
                        summaryNotes = "Camera photo click kar diya gaya."
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED, detail = "Shutter tapped")
                    }

                    is PlannedStepAction.MinimizeActiveApp -> {
                        val svc = accessibility
                        overlayController?.showGuidance("Minimizing ${action.appName ?: "app"}...", isTaskActive = true)
                        val minimized = (svc?.performHome() == true) || launchHomeLauncherFallback()
                        if (!minimized) {
                            val err = "${action.appName ?: "App"} minimize nahi ho paya."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        delay(200L)
                        val appLabel = action.appName ?: "Active app"
                        summaryNotes = if (!summaryNotes.isNullOrBlank()) {
                            "$summaryNotes $appLabel ko minimize karke background mein bhej diya gaya hai."
                        } else {
                            "$appLabel ko minimize karke Home screen par bhej diya gaya hai."
                        }
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED, detail = "Minimized to Home")
                    }

                    is PlannedStepAction.VerifyScreenContent -> {
                        val svc = accessibility
                        val snap = svc?.refreshActiveWindowSnapshot() ?: AccessibleScreenSnapshot()
                        if (snap.isProtectedOrSecure) {
                            val secMsg = "Protected window content read nahi kiya gaya (privacy protection)."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                            summaryNotes = secMsg
                        } else if (action.summarizeVisibleScreen) {
                            summaryNotes = buildScreenSummary(
                                snap = snap,
                                runMode = effectiveRunMode,
                                languageMode = languageMode,
                                allowCloudSummary = allowCloudScreenUpload,
                            )
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                        } else {
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                        }
                    }

                    is PlannedStepAction.ToggleScreenMarkers -> {
                        overlayController?.setShowNumberedMarkers(action.show)
                        if (action.show) {
                            accessibility?.refreshActiveWindowSnapshot()
                        }
                        summaryNotes = if (action.show) {
                            val count = overlayController?.state?.value?.markers?.size ?: 0
                            "Screen par $count interactive markers [1..$count] dikh rahe hain. Boliye: 'Number X dabao' ya 'Number X par <text> likho'."
                        } else {
                            "Screen markers hide kar diye gaye hain."
                        }
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                    }

                    is PlannedStepAction.TapMarkerNumber -> {
                        val svc = accessibility!!
                        svc.refreshActiveWindowSnapshot()
                        val marker = overlayController?.findMarker(action.markerNumber)
                        if (marker == null) {
                            val err = "Screen par marker #${action.markerNumber} nahi mila. Pehle 'Number dikhao' bolkar markers check karein."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            overlayController?.clearTaskOverlay()
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        overlayController.showTargetHighlight(
                            bounds = marker.bounds,
                            label = marker.label,
                            stepInstruction = "Tapping #${marker.number}: ${marker.label}",
                        )
                        delay(260L)
                        val ok = svc.tapAtOverlayBounds(marker.bounds)
                        if (!ok) {
                            val err = "Marker #${marker.number} (${marker.label}) par tap dispatch nahi ho paya."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            overlayController.clearTaskOverlay()
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        delay(400L)
                        svc.refreshActiveWindowSnapshot()
                        summaryNotes = "Marker #${marker.number} (${marker.label}) tap kar diya gaya."
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                    }

                    is PlannedStepAction.LongPressMarkerNumber -> {
                        val svc = accessibility!!
                        svc.refreshActiveWindowSnapshot()
                        val marker = overlayController?.findMarker(action.markerNumber)
                        if (marker == null) {
                            val err = "Screen par marker #${action.markerNumber} nahi mila."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            overlayController?.clearTaskOverlay()
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        overlayController.showTargetHighlight(
                            bounds = marker.bounds,
                            label = marker.label,
                            stepInstruction = "Long pressing #${marker.number}",
                        )
                        delay(240L)
                        val ok = svc.longPressAtOverlayBounds(marker.bounds)
                        if (!ok) {
                            val err = "Marker #${marker.number} par long press fail hua."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            overlayController.clearTaskOverlay()
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        delay(400L)
                        svc.refreshActiveWindowSnapshot()
                        summaryNotes = "Marker #${marker.number} (${marker.label}) par long press complete hua."
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                    }

                    is PlannedStepAction.EnterTextAtMarker -> {
                        val svc = accessibility!!
                        val snap = svc.refreshActiveWindowSnapshot()
                        if (snap.isProtectedOrSecure) {
                            val secMsg = "Protected/password field detect hua — SARA sensitive fields mein auto-type nahi karti."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = secMsg)
                            overlayController?.clearTaskOverlay()
                            return SkydiveExecutionOutcome(AgentId.SECURITY, secMsg, isError = true)
                        }
                        val marker = overlayController?.findMarker(action.markerNumber)
                        if (marker == null) {
                            val err = "Marker #${action.markerNumber} screen par nahi mila."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            overlayController?.clearTaskOverlay()
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        overlayController.showTargetHighlight(
                            bounds = marker.bounds,
                            label = marker.label,
                            stepInstruction = "Typing into #${marker.number}",
                        )
                        delay(220L)
                        svc.tapAtOverlayBounds(marker.bounds)
                        delay(260L)
                        val typed = svc.enterTextInEditableField(action.text)
                        if (!typed) {
                            val err = "Marker #${marker.number} mein text input nahi ho paya."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            overlayController.clearTaskOverlay()
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        delay(500L)
                        svc.refreshActiveWindowSnapshot()
                        summaryNotes = "Marker #${marker.number} par \"${action.text}\" likh diya gaya."
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                    }

                    is PlannedStepAction.SwipeDirection -> {
                        val svc = accessibility!!
                        overlayController?.showGuidance("Swiping ${action.direction.name.lowercase(Locale.ROOT)}...", isTaskActive = true)
                        val ok = svc.performDirectionalSwipe(action.direction)
                        if (!ok) {
                            val err = "${action.direction.name} swipe gesture dispatch nahi ho paya."
                            uiSteps[i] = uiSteps[i].copy(status = StepStatus.FAILED)
                            _taskState.value = _taskState.value.copy(steps = uiSteps.toList(), isRunning = false, errorDetails = err)
                            overlayController?.clearTaskOverlay()
                            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
                        }
                        delay(400L)
                        svc.refreshActiveWindowSnapshot()
                        summaryNotes = "${action.direction.name} swipe complete."
                        uiSteps[i] = uiSteps[i].copy(status = StepStatus.COMPLETED)
                    }
                }

                _taskState.value = _taskState.value.copy(
                    steps = uiSteps.toList(),
                    updatedAt = System.currentTimeMillis(),
                )
            }

            sessionContext = plan.nextContext
            val completionText = summaryNotes ?: "${plan.targetAppName} par '${plan.rawInstruction}' verified tareeke se complete ho gaya."
            overlayController?.clearTaskOverlay()
            _taskState.value = _taskState.value.copy(
                currentApp = plan.targetAppName,
                currentAction = "Completed",
                steps = uiSteps.toList(),
                verificationResult = "All ${uiSteps.size} steps verified",
                errorDetails = null,
                isRunning = false,
                isPaused = false,
                updatedAt = System.currentTimeMillis(),
            )
            executionHistory.recordExecution(
                command = plan.rawInstruction,
                intentType = "SKYDIVE_${plan.agentId.name}",
                agentId = plan.agentId,
                success = true,
                resultMessage = completionText.take(140),
            )
            return SkydiveExecutionOutcome(
                agentId = plan.agentId,
                message = completionText,
                isError = false,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val err = "Automation error: ${e.localizedMessage ?: "Unexpected execution error"}"
            SaraErrorLogger.error("SkydiveEngine", err, e)
            _taskState.value = _taskState.value.copy(
                isRunning = false,
                errorDetails = err,
                verificationResult = "Failed",
                updatedAt = System.currentTimeMillis(),
            )
            executionHistory.recordExecution(plan.rawInstruction, "SKYDIVE_ERROR", plan.agentId, false, err)
            return SkydiveExecutionOutcome(plan.agentId, err, isError = true)
        }
    }

    private suspend fun awaitIfPaused() {
        while (pausedFlag && !cancelledFlag) {
            delay(180L)
        }
    }

    private suspend fun finishCancelled(
        plan: SkydivePlan,
        uiSteps: MutableList<TaskStep>,
    ): SkydiveExecutionOutcome {
        val msg = "Task '${plan.rawInstruction}' user dwara stop kar diya gaya."
        executionHistory.recordExecution(plan.rawInstruction, "SKYDIVE_CANCELLED", plan.agentId, false, msg)
        return SkydiveExecutionOutcome(plan.agentId, msg, isError = true)
    }

    private fun openAppOrFallback(
        action: PlannedStepAction.OpenAppOrUri,
        preferFallbackUri: Boolean = false,
    ): Triple<Boolean, String, Boolean> {
        val pm = appContext.packageManager
        if (preferFallbackUri && !action.fallbackUri.isNullOrBlank()) {
            val uriIntent = Intent(Intent.ACTION_VIEW, Uri.parse(action.fallbackUri)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val started = runCatching { appContext.startActivity(uriIntent) }.isSuccess
            if (started) {
                return Triple(true, "Opened ${action.appName} search/view directly", true)
            }
        }
        if (!action.intentAction.isNullOrBlank()) {
            val actionIntent = Intent(action.intentAction).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val started = runCatching { appContext.startActivity(actionIntent) }.isSuccess
            if (started) {
                return Triple(true, "Opened ${action.appName}", false)
            }
        }
        if (!action.packageName.isNullOrBlank()) {
            val launchIntent = pm.getLaunchIntentForPackage(action.packageName)
            if (launchIntent != null) {
                val started = runCatching {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    appContext.startActivity(launchIntent)
                }.isSuccess
                if (started) {
                    return Triple(true, "Opened ${action.appName} (${action.packageName})", false)
                }
            }
        }
        if (action.packageName.isNullOrBlank() && action.appName.isNotBlank()) {
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = runCatching { pm.queryIntentActivities(mainIntent, android.content.pm.PackageManager.MATCH_ALL) }.getOrDefault(emptyList())
            val q = action.appName.trim().lowercase(Locale.ROOT)
            val matched = apps.firstOrNull { info ->
                val label = info.loadLabel(pm).toString().lowercase(Locale.ROOT)
                label == q || label.contains(q) || q.contains(label)
            }
            val launchIntent = matched?.activityInfo?.packageName?.let { pm.getLaunchIntentForPackage(it) }
            if (launchIntent != null) {
                val started = runCatching {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    appContext.startActivity(launchIntent)
                }.isSuccess
                if (started) {
                    return Triple(true, "Opened ${matched.loadLabel(pm)}", false)
                }
            }
        }
        if (!action.fallbackUri.isNullOrBlank()) {
            val uriIntent = Intent(Intent.ACTION_VIEW, Uri.parse(action.fallbackUri)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val started = runCatching { appContext.startActivity(uriIntent) }.isSuccess
            if (started) {
                return Triple(true, "Opened ${action.appName} link", true)
            }
        }
        return Triple(false, "${action.appName} device par installed nahi mila.", false)
    }

    private fun launchHomeLauncherFallback(): Boolean {
        return runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(homeIntent)
        }.isSuccess
    }

    private fun findFirstContentCardLabel(snap: AccessibleScreenSnapshot): String? {
        val blocked = setOf("search", "back", "navigate up", "home", "more options", "share", "settings")
        return snap.elements.firstOrNull { el ->
            val label = el.text.ifBlank { el.contentDescription }.trim()
            val lower = label.lowercase(Locale.ROOT)
            el.clickable && !el.editable && label.length >= 6 && blocked.none { lower == it }
        }?.let { it.text.ifBlank { it.contentDescription } }
    }

    private suspend fun buildScreenSummary(
        snap: AccessibleScreenSnapshot,
        runMode: EffectiveRunMode,
        languageMode: LanguageMode,
        allowCloudSummary: Boolean,
    ): String {
        val lines = snap.summaryLines(limit = 10)
        if (lines.isEmpty()) {
            return "Active screen (${snap.packageName.ifBlank { "foreground app" }}) par readable UI text nahi mila."
        }
        val joined = lines.joinToString("\n")
        val ai = onlineAiProvider
        if (runMode == EffectiveRunMode.ONLINE && allowCloudSummary && ai != null) {
            val prompt = "Summarize these visible Android UI elements concisely in 2-3 helpful sentences (no hallucination):\n$joined"
            val aiText = runCatching {
                ai.streamResponse(prompt, languageMode).firstOrNull()
            }.getOrNull()
            if (!aiText.isNullOrBlank()) {
                return aiText
            }
        }
        return "Screen (${snap.packageName.ifBlank { "Active App" }}) Summary:\n$joined"
    }
}
