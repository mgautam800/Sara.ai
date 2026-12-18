package com.example.core.automation

import com.example.core.model.AgentId
import com.example.services.AccessibilityEditorAction
import java.net.URLEncoder
import java.util.Locale

data class SkydiveSessionContext(
    val lastOpenedAppPackage: String? = null,
    val lastAppDisplayName: String? = null,
    val lastSearchSubject: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)

enum class GlobalActionType {
    BACK,
    HOME,
    RECENTS,
    NOTIFICATIONS,
    QUICK_SETTINGS,
    ALL_APPS,
    SPLIT_SCREEN,
    POWER_MENU,
    LOCK_SCREEN,
    TAKE_SCREENSHOT,
}

enum class SwipeDir {
    LEFT,
    RIGHT,
    UP,
    DOWN,
}

sealed interface PlannedStepAction {
    data class OpenAppOrUri(
        val appName: String,
        val packageName: String?,
        val fallbackUri: String? = null,
        val intentAction: String? = null,
    ) : PlannedStepAction

    data class WaitForUi(
        val millis: Long = 1100L,
        val expectedPackage: String? = null,
    ) : PlannedStepAction

    data class TapElement(
        val queries: List<String>,
        val fallbackFirstContentCard: Boolean = false,
    ) : PlannedStepAction

    data class LongPressElement(
        val queries: List<String>,
    ) : PlannedStepAction

    data class DoubleTapElement(
        val query: String? = null,
    ) : PlannedStepAction

    data class EnterTextAndSubmit(
        val text: String,
        val fieldHint: String? = null,
        val submit: Boolean = true,
    ) : PlannedStepAction

    data class EditorCommand(
        val action: AccessibilityEditorAction,
    ) : PlannedStepAction

    data class ScrollDirection(
        val forward: Boolean,
    ) : PlannedStepAction

    data class ScrollToEdge(
        val toBottom: Boolean,
    ) : PlannedStepAction

    data class GlobalNavAction(
        val actionType: GlobalActionType,
    ) : PlannedStepAction

    data class ClickCameraShutter(
        val preferFrontCamera: Boolean = false,
    ) : PlannedStepAction

    data class MinimizeActiveApp(
        val appName: String? = null,
    ) : PlannedStepAction

    data class VerifyScreenContent(
        val expectedKeywords: List<String> = emptyList(),
        val summarizeVisibleScreen: Boolean = false,
    ) : PlannedStepAction

    data class SensitiveApprovalCheckpoint(
        val category: String,
        val promptMessage: String,
    ) : PlannedStepAction

    data class ToggleScreenMarkers(
        val show: Boolean,
    ) : PlannedStepAction

    data class TapMarkerNumber(
        val markerNumber: Int,
    ) : PlannedStepAction

    data class LongPressMarkerNumber(
        val markerNumber: Int,
    ) : PlannedStepAction

    data class EnterTextAtMarker(
        val markerNumber: Int,
        val text: String,
    ) : PlannedStepAction

    data class SwipeDirection(
        val direction: SwipeDir,
    ) : PlannedStepAction
}

data class PlannedStepSpec(
    val label: String,
    val targetApp: String,
    val action: PlannedStepAction,
    val requiresAccessibility: Boolean = false,
)

data class SkydivePlan(
    val taskId: String,
    val rawInstruction: String,
    val agentId: AgentId,
    val targetAppName: String,
    val targetPackage: String?,
    val nextContext: SkydiveSessionContext,
    val steps: List<PlannedStepSpec>,
)

class SkydiveActionPlanner {

    fun tryPlan(
        rawCommand: String,
        prefs: SecurityApprovalPreferences,
        context: SkydiveSessionContext = SkydiveSessionContext(),
    ): SkydivePlan? {
        val trimmed = rawCommand.trim()
        if (trimmed.isBlank()) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        val taskId = "SKY-${(System.currentTimeMillis() % 10000).toString().padStart(4, '0')}"

        val sensitiveGate = detectSensitivityGate(lower, prefs)

        // 1. Contextual follow-up: "Uski latest post kholo", "first post open karo", "latest video kholo"
        if (isContextualPostFollowUp(lower) && !context.lastAppDisplayName.isNullOrBlank()) {
            val steps = mutableListOf(
                PlannedStepSpec(
                    label = "Read visible ${context.lastAppDisplayName} screen elements",
                    targetApp = context.lastAppDisplayName,
                    action = PlannedStepAction.VerifyScreenContent(summarizeVisibleScreen = false),
                    requiresAccessibility = true,
                ),
                PlannedStepSpec(
                    label = "Open latest visible post/reel for ${context.lastSearchSubject ?: "profile"}",
                    targetApp = context.lastAppDisplayName,
                    action = PlannedStepAction.TapElement(
                        queries = listOf("photo by", "reel", "video", "post", "row_feed", "clips"),
                        fallbackFirstContentCard = true,
                    ),
                    requiresAccessibility = true,
                ),
                PlannedStepSpec(
                    label = "Verify post opened on screen",
                    targetApp = context.lastAppDisplayName,
                    action = PlannedStepAction.VerifyScreenContent(summarizeVisibleScreen = true),
                    requiresAccessibility = true,
                ),
            )
            sensitiveGate?.let { steps.add(0, it) }
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.SOCIAL_MEDIA,
                targetAppName = context.lastAppDisplayName,
                targetPackage = context.lastOpenedAppPackage,
                nextContext = context.copy(updatedAt = System.currentTimeMillis()),
                steps = steps,
            )
        }

        // 1b. Camera Open + Click Photo + Minimize compound workflow
        // e.g. "Pahle camera open kro photo click kro fir camera minimum kro"
        if (isCameraPhotoOrCompoundCommand(lower)) {
            val wantsOpenCamera = lower.contains("camera") &&
                (hasOpenVerb(lower) || lower.contains("pahle") || lower.contains("pehle") || lower.contains("photo") || lower.contains("pic"))
            val wantsClickPhoto = hasCameraCaptureVerb(lower)
            val wantsMinimize = hasMinimizeVerb(lower)

            val steps = mutableListOf<PlannedStepSpec>()
            if (wantsOpenCamera) {
                steps += PlannedStepSpec(
                    label = "Open Camera app",
                    targetApp = "Camera",
                    action = PlannedStepAction.OpenAppOrUri(
                        appName = "Camera",
                        packageName = null,
                        intentAction = ACTION_STILL_IMAGE_CAMERA,
                    ),
                )
                steps += PlannedStepSpec(
                    label = "Wait for Camera viewfinder",
                    targetApp = "Camera",
                    action = PlannedStepAction.WaitForUi(1400L, null),
                )
            }
            if (wantsClickPhoto) {
                steps += PlannedStepSpec(
                    label = "Tap Camera Shutter to click photo",
                    targetApp = "Camera",
                    action = PlannedStepAction.ClickCameraShutter(
                        preferFrontCamera = lower.contains("selfie") || lower.contains("front"),
                    ),
                    requiresAccessibility = true,
                )
            }
            if (wantsMinimize) {
                if (wantsClickPhoto) {
                    steps += PlannedStepSpec(
                        label = "Wait for photo save",
                        targetApp = "Camera",
                        action = PlannedStepAction.WaitForUi(850L, null),
                    )
                }
                steps += PlannedStepSpec(
                    label = "Minimize Camera to Home screen",
                    targetApp = "Camera",
                    action = PlannedStepAction.MinimizeActiveApp("Camera"),
                    requiresAccessibility = false,
                )
            }
            if (steps.isNotEmpty()) {
                sensitiveGate?.let { steps.add(0, it) }
                return SkydivePlan(
                    taskId = taskId,
                    rawInstruction = trimmed,
                    agentId = AgentId.PHONE_CONTROL,
                    targetAppName = "Camera",
                    targetPackage = context.lastOpenedAppPackage,
                    nextContext = SkydiveSessionContext(context.lastOpenedAppPackage, "Camera", "photo"),
                    steps = steps,
                )
            }
        }

        // 2. YouTube multi-step workflow ("YouTube kholo aur Kyunki Tum Hi Ho song play karo")
        if ((lower.contains("youtube") || lower.contains("you tube")) &&
            (lower.contains("play") || lower.contains("chalao") || lower.contains("search") || lower.contains("baja") || lower.contains("song"))
        ) {
            val query = extractYouTubeQuery(trimmed)
            if (query.isNotBlank()) {
                val searchUrl = "https://www.youtube.com/results?search_query=${URLEncoder.encode(query, "UTF-8")}"
                val steps = mutableListOf(
                    PlannedStepSpec(
                        label = "Open YouTube app",
                        targetApp = "YouTube",
                        action = PlannedStepAction.OpenAppOrUri(
                            appName = "YouTube",
                            packageName = PKG_YOUTUBE,
                            fallbackUri = searchUrl,
                        ),
                    ),
                    PlannedStepSpec(
                        label = "Wait for YouTube window",
                        targetApp = "YouTube",
                        action = PlannedStepAction.WaitForUi(1200L, PKG_YOUTUBE),
                    ),
                    PlannedStepSpec(
                        label = "Tap YouTube Search bar",
                        targetApp = "YouTube",
                        action = PlannedStepAction.TapElement(
                            queries = listOf("search", "search youtube", "menu_search"),
                        ),
                        requiresAccessibility = true,
                    ),
                    PlannedStepSpec(
                        label = "Search \"$query\"",
                        targetApp = "YouTube",
                        action = PlannedStepAction.EnterTextAndSubmit(query),
                        requiresAccessibility = true,
                    ),
                    PlannedStepSpec(
                        label = "Tap top result for \"$query\"",
                        targetApp = "YouTube",
                        action = PlannedStepAction.TapElement(
                            queries = listOf(query, "play", "views", "watch"),
                            fallbackFirstContentCard = true,
                        ),
                        requiresAccessibility = true,
                    ),
                    PlannedStepSpec(
                        label = "Verify video playback screen",
                        targetApp = "YouTube",
                        action = PlannedStepAction.VerifyScreenContent(expectedKeywords = listOf(query)),
                        requiresAccessibility = true,
                    ),
                )
                sensitiveGate?.let { steps.add(0, it) }
                return SkydivePlan(
                    taskId = taskId,
                    rawInstruction = trimmed,
                    agentId = AgentId.WEB_RESEARCH,
                    targetAppName = "YouTube",
                    targetPackage = PKG_YOUTUBE,
                    nextContext = SkydiveSessionContext(PKG_YOUTUBE, "YouTube", query),
                    steps = steps,
                )
            }
        }

        // 3. Instagram profile / search workflow ("Instagram kholo aur Salman Khan ki profile open karo")
        if (lower.contains("instagram") &&
            (lower.contains("profile") || lower.contains("search") || lower.contains("post") || lower.contains("reel") || lower.contains("aur") || lower.contains("ki "))
        ) {
            val subject = extractInstagramSubject(trimmed)
            val steps = mutableListOf(
                PlannedStepSpec(
                    label = "Open Instagram",
                    targetApp = "Instagram",
                    action = PlannedStepAction.OpenAppOrUri(
                        appName = "Instagram",
                        packageName = PKG_INSTAGRAM,
                        fallbackUri = if (subject.isNotBlank()) "https://www.instagram.com/${subject.replace(" ", "").lowercase(Locale.ROOT)}/" else null,
                    ),
                ),
                PlannedStepSpec(
                    label = "Wait for Instagram window",
                    targetApp = "Instagram",
                    action = PlannedStepAction.WaitForUi(1200L, PKG_INSTAGRAM),
                ),
            )
            if (subject.isNotBlank()) {
                steps += PlannedStepSpec(
                    label = "Tap Instagram Search",
                    targetApp = "Instagram",
                    action = PlannedStepAction.TapElement(
                        queries = listOf("search and explore", "search_tab", "search"),
                    ),
                    requiresAccessibility = true,
                )
                steps += PlannedStepSpec(
                    label = "Search \"$subject\"",
                    targetApp = "Instagram",
                    action = PlannedStepAction.EnterTextAndSubmit(subject),
                    requiresAccessibility = true,
                )
                steps += PlannedStepSpec(
                    label = "Open \"$subject\" profile",
                    targetApp = "Instagram",
                    action = PlannedStepAction.TapElement(
                        queries = listOf(subject),
                        fallbackFirstContentCard = true,
                    ),
                    requiresAccessibility = true,
                )
            }
            steps += PlannedStepSpec(
                label = "Verify Instagram profile on screen",
                targetApp = "Instagram",
                action = PlannedStepAction.VerifyScreenContent(expectedKeywords = if (subject.isNotBlank()) listOf(subject) else emptyList()),
                requiresAccessibility = true,
            )
            sensitiveGate?.let { steps.add(0, it) }
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.SOCIAL_MEDIA,
                targetAppName = "Instagram",
                targetPackage = PKG_INSTAGRAM,
                nextContext = SkydiveSessionContext(PKG_INSTAGRAM, "Instagram", subject.ifBlank { null }),
                steps = steps,
            )
        }

        // 3b. WhatsApp multi-step messaging workflow ("WhatsApp kholo aur Rahul ko message bhejo hello")
        if (lower.contains("whatsapp") &&
            (lower.contains("message") || lower.contains("msg") || lower.contains("bhejo") || lower.contains("send") || lower.contains("chat"))
        ) {
            val (recipient, msgText) = extractWhatsAppRecipientAndMessage(trimmed)
            val steps = mutableListOf(
                PlannedStepSpec(
                    label = "Open WhatsApp",
                    targetApp = "WhatsApp",
                    action = PlannedStepAction.OpenAppOrUri(
                        appName = "WhatsApp",
                        packageName = PKG_WHATSAPP,
                    ),
                ),
                PlannedStepSpec(
                    label = "Wait for WhatsApp window",
                    targetApp = "WhatsApp",
                    action = PlannedStepAction.WaitForUi(1200L, PKG_WHATSAPP),
                ),
            )
            if (recipient.isNotBlank()) {
                steps += PlannedStepSpec(
                    label = "Tap WhatsApp Search",
                    targetApp = "WhatsApp",
                    action = PlannedStepAction.TapElement(
                        queries = listOf("search", "menuitem_search", "search..."),
                    ),
                    requiresAccessibility = true,
                )
                steps += PlannedStepSpec(
                    label = "Search \"$recipient\"",
                    targetApp = "WhatsApp",
                    action = PlannedStepAction.EnterTextAndSubmit(recipient),
                    requiresAccessibility = true,
                )
                steps += PlannedStepSpec(
                    label = "Open chat with \"$recipient\"",
                    targetApp = "WhatsApp",
                    action = PlannedStepAction.TapElement(
                        queries = listOf(recipient),
                        fallbackFirstContentCard = true,
                    ),
                    requiresAccessibility = true,
                )
                if (msgText.isNotBlank()) {
                    steps += PlannedStepSpec(
                        label = "Type message \"$msgText\"",
                        targetApp = "WhatsApp",
                        action = PlannedStepAction.EnterTextAndSubmit(msgText),
                        requiresAccessibility = true,
                    )
                }
            }
            steps += PlannedStepSpec(
                label = "Verify WhatsApp chat on screen",
                targetApp = "WhatsApp",
                action = PlannedStepAction.VerifyScreenContent(
                    expectedKeywords = if (recipient.isNotBlank()) listOf(recipient) else emptyList(),
                    summarizeVisibleScreen = true,
                ),
                requiresAccessibility = true,
            )
            sensitiveGate?.let { steps.add(0, it) }
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.SOCIAL_MEDIA,
                targetAppName = "WhatsApp",
                targetPackage = PKG_WHATSAPP,
                nextContext = SkydiveSessionContext(PKG_WHATSAPP, "WhatsApp", recipient.ifBlank { null }),
                steps = steps,
            )
        }

        // 4. Chrome / Browser multi-step search & summarize
        if (lower.contains("chrome") && (lower.contains("search") || lower.contains("kholo") || lower.contains("open") || lower.contains("summarize"))) {
            val query = extractChromeQuery(trimmed)
            val searchUrl = if (query.isNotBlank()) {
                "https://www.google.com/search?q=${URLEncoder.encode(query, "UTF-8")}"
            } else {
                "https://www.google.com"
            }
            val steps = mutableListOf(
                PlannedStepSpec(
                    label = "Open Chrome browser",
                    targetApp = "Chrome",
                    action = PlannedStepAction.OpenAppOrUri(
                        appName = "Chrome",
                        packageName = PKG_CHROME,
                        fallbackUri = searchUrl,
                    ),
                ),
                PlannedStepSpec(
                    label = "Wait for Chrome page load",
                    targetApp = "Chrome",
                    action = PlannedStepAction.WaitForUi(1200L, PKG_CHROME),
                ),
            )
            if (query.isNotBlank()) {
                steps += PlannedStepSpec(
                    label = "Locate search results for \"$query\"",
                    targetApp = "Chrome",
                    action = PlannedStepAction.VerifyScreenContent(expectedKeywords = listOf(query)),
                    requiresAccessibility = true,
                )
                if (lower.contains("result") || lower.contains("article") || lower.contains("open") || lower.contains("summarize")) {
                    steps += PlannedStepSpec(
                        label = "Open top search result",
                        targetApp = "Chrome",
                        action = PlannedStepAction.TapElement(
                            queries = listOf(query, "tutorial", "guide"),
                            fallbackFirstContentCard = true,
                        ),
                        requiresAccessibility = true,
                    )
                }
            }
            steps += PlannedStepSpec(
                label = "Read & summarize visible page",
                targetApp = "Chrome",
                action = PlannedStepAction.VerifyScreenContent(summarizeVisibleScreen = true),
                requiresAccessibility = true,
            )
            sensitiveGate?.let { steps.add(0, it) }
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.WEB_RESEARCH,
                targetAppName = "Chrome",
                targetPackage = PKG_CHROME,
                nextContext = SkydiveSessionContext(PKG_CHROME, "Chrome", query.ifBlank { null }),
                steps = steps,
            )
        }

        // 5. Direct Accessibility Global / Screen Navigation Actions
        if (lower == "back" || lower.contains("back jao") || lower.contains("go back") || lower.contains("piche jao")) {
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.PHONE_CONTROL,
                targetAppName = context.lastAppDisplayName ?: "Current Screen",
                targetPackage = context.lastOpenedAppPackage,
                nextContext = context,
                steps = listOf(
                    PlannedStepSpec(
                        label = "Perform Back navigation",
                        targetApp = "Android System",
                        action = PlannedStepAction.GlobalNavAction(GlobalActionType.BACK),
                        requiresAccessibility = true,
                    ),
                ),
            )
        }

        if (lower == "home" || lower.contains("home screen") || lower.contains("home jao") || lower.contains("go home")) {
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.PHONE_CONTROL,
                targetAppName = "Home Screen",
                targetPackage = null,
                nextContext = context,
                steps = listOf(
                    PlannedStepSpec(
                        label = "Go to Android Home screen",
                        targetApp = "Android System",
                        action = PlannedStepAction.GlobalNavAction(GlobalActionType.HOME),
                        requiresAccessibility = false,
                    ),
                ),
            )
        }

        if (lower.contains("recent app") || lower == "recents" || lower.contains("recents kholo") || lower.contains("app switcher")) {
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.PHONE_CONTROL,
                targetAppName = "Recent Apps",
                targetPackage = null,
                nextContext = context,
                steps = listOf(
                    PlannedStepSpec(
                        label = "Open Android Recent Apps switcher",
                        targetApp = "Android System",
                        action = PlannedStepAction.GlobalNavAction(GlobalActionType.RECENTS),
                        requiresAccessibility = true,
                    ),
                ),
            )
        }

        // 5-sys. Android System Panels: Notifications, Quick Settings, All Apps Drawer, Split Screen
        if (lower.contains("notification panel") || lower.contains("notifications kholo") ||
            lower.contains("notification shade") || lower.contains("notifications dikhao") ||
            lower == "notifications" || lower == "notification kholo"
        ) {
            return singleGlobalSystemPlan(taskId, trimmed, "Notification Shade", GlobalActionType.NOTIFICATIONS, context)
        }

        if (lower.contains("quick settings") || lower.contains("quick setting") ||
            lower.contains("control center") || lower.contains("status bar neeche")
        ) {
            return singleGlobalSystemPlan(taskId, trimmed, "Quick Settings", GlobalActionType.QUICK_SETTINGS, context)
        }

        if (lower.contains("all apps") || lower.contains("app drawer") || lower.contains("saare apps kholo")) {
            return singleGlobalSystemPlan(taskId, trimmed, "All Apps Drawer", GlobalActionType.ALL_APPS, context)
        }

        if (lower.contains("split screen") || lower.contains("multi window")) {
            return singleGlobalSystemPlan(taskId, trimmed, "Split Screen", GlobalActionType.SPLIT_SCREEN, context)
        }

        // 5a. Minimize ANY App ("Camera minimum kro", "YouTube minimize karo", "Pahle WhatsApp kholo fir minimize karo")
        if (hasMinimizeVerb(lower)) {
            val openAndMinimizeApp = if (hasOpenVerb(lower)) extractAppNameFromCompoundMinimize(trimmed) else null
            if (!openAndMinimizeApp.isNullOrBlank()) {
                val knownPkg = resolveKnownPackage(openAndMinimizeApp)
                val steps = listOf(
                    PlannedStepSpec(
                        label = "Open $openAndMinimizeApp",
                        targetApp = openAndMinimizeApp,
                        action = PlannedStepAction.OpenAppOrUri(
                            appName = openAndMinimizeApp,
                            packageName = knownPkg,
                        ),
                    ),
                    PlannedStepSpec(
                        label = "Wait for $openAndMinimizeApp window",
                        targetApp = openAndMinimizeApp,
                        action = PlannedStepAction.WaitForUi(1300L, knownPkg),
                    ),
                    PlannedStepSpec(
                        label = "Minimize $openAndMinimizeApp to background",
                        targetApp = openAndMinimizeApp,
                        action = PlannedStepAction.MinimizeActiveApp(openAndMinimizeApp),
                        requiresAccessibility = false,
                    ),
                )
                return SkydivePlan(
                    taskId = taskId,
                    rawInstruction = trimmed,
                    agentId = AgentId.PHONE_CONTROL,
                    targetAppName = openAndMinimizeApp,
                    targetPackage = knownPkg,
                    nextContext = SkydiveSessionContext(knownPkg, openAndMinimizeApp, null),
                    steps = steps,
                )
            }
            val targetApp = extractMinimizeTargetApp(trimmed) ?: context.lastAppDisplayName ?: "Active App"
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.PHONE_CONTROL,
                targetAppName = targetApp,
                targetPackage = context.lastOpenedAppPackage,
                nextContext = context,
                steps = listOf(
                    PlannedStepSpec(
                        label = "Minimize $targetApp to background",
                        targetApp = targetApp,
                        action = PlannedStepAction.MinimizeActiveApp(targetApp),
                        requiresAccessibility = false,
                    ),
                ),
            )
        }

        if (lower.contains("scroll to top") || lower.contains("top par jao") || lower.contains("sabse upar")) {
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.PHONE_CONTROL,
                targetAppName = context.lastAppDisplayName ?: "Active Screen",
                targetPackage = context.lastOpenedAppPackage,
                nextContext = context,
                steps = listOf(
                    PlannedStepSpec(
                        label = "Scroll to top of screen",
                        targetApp = context.lastAppDisplayName ?: "Active Screen",
                        action = PlannedStepAction.ScrollToEdge(toBottom = false),
                        requiresAccessibility = true,
                    ),
                ),
            )
        }

        if (lower.contains("scroll to bottom") || lower.contains("bottom par jao") || lower.contains("sabse neeche")) {
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.PHONE_CONTROL,
                targetAppName = context.lastAppDisplayName ?: "Active Screen",
                targetPackage = context.lastOpenedAppPackage,
                nextContext = context,
                steps = listOf(
                    PlannedStepSpec(
                        label = "Scroll to bottom of screen",
                        targetApp = context.lastAppDisplayName ?: "Active Screen",
                        action = PlannedStepAction.ScrollToEdge(toBottom = true),
                        requiresAccessibility = true,
                    ),
                ),
            )
        }

        if (lower.contains("scroll down") || lower.contains("neeche scroll") || lower.contains("niche scroll") ||
            lower.contains("page down") || lower.contains("scroll up") || lower.contains("upar scroll") || lower.contains("page up")
        ) {
            val forward = !(lower.contains("up") || lower.contains("upar"))
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.PHONE_CONTROL,
                targetAppName = context.lastAppDisplayName ?: "Active Screen",
                targetPackage = context.lastOpenedAppPackage,
                nextContext = context,
                steps = listOf(
                    PlannedStepSpec(
                        label = if (forward) "Scroll forward / down" else "Scroll backward / up",
                        targetApp = context.lastAppDisplayName ?: "Active Screen",
                        action = PlannedStepAction.ScrollDirection(forward),
                        requiresAccessibility = true,
                    ),
                ),
            )
        }

        if (lower.contains("read screen") || lower.contains("screen padho") || lower.contains("screen summarize") ||
            lower.contains("screen par kya") || lower.contains("visible elements")
        ) {
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.VISION,
                targetAppName = context.lastAppDisplayName ?: "Active Screen",
                targetPackage = context.lastOpenedAppPackage,
                nextContext = context,
                steps = listOf(
                    PlannedStepSpec(
                        label = "Read visible UI tree on active screen",
                        targetApp = "Active Screen",
                        action = PlannedStepAction.VerifyScreenContent(summarizeVisibleScreen = true),
                        requiresAccessibility = true,
                    ),
                ),
            )
        }

        // 5b. Screen Marker Overlay Toggle ("Number dikhao", "Show grid", "Show markers", "Markers hatao")
        if (isShowMarkersCommand(lower)) {
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.VISION,
                targetAppName = "SARA Overlay",
                targetPackage = null,
                nextContext = context,
                steps = listOf(
                    PlannedStepSpec(
                        label = "Show numbered screen markers [1, 2, 3...]",
                        targetApp = "SARA Overlay",
                        action = PlannedStepAction.ToggleScreenMarkers(show = true),
                        requiresAccessibility = true,
                    ),
                ),
            )
        }
        if (isHideMarkersCommand(lower)) {
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.VISION,
                targetAppName = "SARA Overlay",
                targetPackage = null,
                nextContext = context,
                steps = listOf(
                    PlannedStepSpec(
                        label = "Hide numbered screen markers",
                        targetApp = "SARA Overlay",
                        action = PlannedStepAction.ToggleScreenMarkers(show = false),
                        requiresAccessibility = false,
                    ),
                ),
            )
        }

        // 5c. Numbered Marker Voice Actions ("Number 2 par hello likho", "Number 3 dabao", "Hold number 2")
        extractMarkerTextCommand(trimmed)?.let { (markerNum, textToType) ->
            val steps = mutableListOf(
                PlannedStepSpec(
                    label = "Type \"$textToType\" at marker #$markerNum",
                    targetApp = context.lastAppDisplayName ?: "Active Screen",
                    action = PlannedStepAction.EnterTextAtMarker(markerNum, textToType),
                    requiresAccessibility = true,
                ),
            )
            sensitiveGate?.let { steps.add(0, it) }
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.PHONE_CONTROL,
                targetAppName = context.lastAppDisplayName ?: "Active Screen",
                targetPackage = context.lastOpenedAppPackage,
                nextContext = context,
                steps = steps,
            )
        }

        extractMarkerLongPressNumber(lower)?.let { markerNum ->
            val steps = mutableListOf(
                PlannedStepSpec(
                    label = "Long press marker #$markerNum",
                    targetApp = context.lastAppDisplayName ?: "Active Screen",
                    action = PlannedStepAction.LongPressMarkerNumber(markerNum),
                    requiresAccessibility = true,
                ),
            )
            sensitiveGate?.let { steps.add(0, it) }
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.PHONE_CONTROL,
                targetAppName = context.lastAppDisplayName ?: "Active Screen",
                targetPackage = context.lastOpenedAppPackage,
                nextContext = context,
                steps = steps,
            )
        }

        extractMarkerTapNumber(lower)?.let { markerNum ->
            val steps = mutableListOf(
                PlannedStepSpec(
                    label = "Tap marker #$markerNum",
                    targetApp = context.lastAppDisplayName ?: "Active Screen",
                    action = PlannedStepAction.TapMarkerNumber(markerNum),
                    requiresAccessibility = true,
                ),
            )
            sensitiveGate?.let { steps.add(0, it) }
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.PHONE_CONTROL,
                targetAppName = context.lastAppDisplayName ?: "Active Screen",
                targetPackage = context.lastOpenedAppPackage,
                nextContext = context,
                steps = steps,
            )
        }

        // 5c-bis. Universal Voice Editor Commands ("Clear text", "Select all", "Copy", "Paste", "Press enter")
        detectEditorCommand(lower)?.let { editorAction ->
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.PHONE_CONTROL,
                targetAppName = context.lastAppDisplayName ?: "Active Input",
                targetPackage = context.lastOpenedAppPackage,
                nextContext = context,
                steps = listOf(
                    PlannedStepSpec(
                        label = "Run ${editorAction.name.lowercase(Locale.ROOT)} on active text field",
                        targetApp = context.lastAppDisplayName ?: "Active Input",
                        action = PlannedStepAction.EditorCommand(editorAction),
                        requiresAccessibility = true,
                    ),
                ),
            )
        }

        // 5c-ter. Universal Voice Typing ("Type hello world", "Search mein Android likho")
        extractDirectVoiceDictation(trimmed, lower)?.let { (textToType, fieldHint) ->
            val steps = mutableListOf(
                PlannedStepSpec(
                    label = if (fieldHint != null) "Type \"$textToType\" in $fieldHint" else "Voice type \"$textToType\"",
                    targetApp = context.lastAppDisplayName ?: "Active Input",
                    action = PlannedStepAction.EnterTextAndSubmit(text = textToType, fieldHint = fieldHint, submit = false),
                    requiresAccessibility = true,
                ),
            )
            sensitiveGate?.let { steps.add(0, it) }
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.PHONE_CONTROL,
                targetAppName = context.lastAppDisplayName ?: "Active Input",
                targetPackage = context.lastOpenedAppPackage,
                nextContext = context,
                steps = steps,
            )
        }

        // 5d. Directional Swipes ("Swipe left", "Right swipe karo")
        extractSwipeDirection(lower)?.let { dir ->
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.PHONE_CONTROL,
                targetAppName = context.lastAppDisplayName ?: "Active Screen",
                targetPackage = context.lastOpenedAppPackage,
                nextContext = context,
                steps = listOf(
                    PlannedStepSpec(
                        label = "Swipe ${dir.name.lowercase(Locale.ROOT)} on screen",
                        targetApp = context.lastAppDisplayName ?: "Active Screen",
                        action = PlannedStepAction.SwipeDirection(dir),
                        requiresAccessibility = true,
                    ),
                ),
            )
        }

        // 6a. Double tap & Long press by label ("Double tap", "Long press Settings")
        if (lower.startsWith("double tap") || lower.contains("double click")) {
            val targetLabel = trimmed
                .replace(Regex("(?i)^(hey|hi)?\\s*sara[,:]?\\s*"), "")
                .replace(Regex("(?i)\\b(double tap|double click|par|pe|karo|button)\\b"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .ifBlank { null }
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.PHONE_CONTROL,
                targetAppName = context.lastAppDisplayName ?: "Active Screen",
                targetPackage = context.lastOpenedAppPackage,
                nextContext = context,
                steps = listOf(
                    PlannedStepSpec(
                        label = if (targetLabel != null) "Double tap \"$targetLabel\"" else "Double tap screen",
                        targetApp = context.lastAppDisplayName ?: "Active Screen",
                        action = PlannedStepAction.DoubleTapElement(targetLabel),
                        requiresAccessibility = true,
                    ),
                ),
            )
        }

        if (lower.startsWith("long press ") || lower.startsWith("hold ") || lower.contains("dabaye rakho")) {
            val targetLabel = trimmed
                .replace(Regex("(?i)^(hey|hi)?\\s*sara[,:]?\\s*"), "")
                .replace(Regex("(?i)\\b(long press|hold|dabaye rakho|par|pe|karo|button)\\b"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (targetLabel.isNotBlank()) {
                return SkydivePlan(
                    taskId = taskId,
                    rawInstruction = trimmed,
                    agentId = AgentId.PHONE_CONTROL,
                    targetAppName = context.lastAppDisplayName ?: "Active Screen",
                    targetPackage = context.lastOpenedAppPackage,
                    nextContext = context,
                    steps = listOf(
                        PlannedStepSpec(
                            label = "Long press \"$targetLabel\"",
                            targetApp = context.lastAppDisplayName ?: "Active Screen",
                            action = PlannedStepAction.LongPressElement(listOf(targetLabel)),
                            requiresAccessibility = true,
                        ),
                    ),
                )
            }
        }

        // 6. Explicit UI Tap command ("tap <label>" / "<label> dabao" / "<label> par click karo")
        if (lower.startsWith("tap ") || lower.startsWith("click ") || lower.startsWith("press ") ||
            lower.contains("par tap karo") || lower.contains("par click karo") ||
            lower.endsWith(" dabao") || lower.endsWith(" press karo")
        ) {
            val targetLabel = trimmed
                .replace(Regex("(?i)^(hey|hi)?\\s*sara[,:]?\\s*"), "")
                .replace(Regex("(?i)\\b(tap|click|press|dabao|par|pe|karo|button)\\b"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (targetLabel.isNotBlank()) {
                val steps = mutableListOf(
                    PlannedStepSpec(
                        label = "Tap \"$targetLabel\" on screen",
                        targetApp = context.lastAppDisplayName ?: "Active Screen",
                        action = PlannedStepAction.TapElement(listOf(targetLabel)),
                        requiresAccessibility = true,
                    ),
                )
                sensitiveGate?.let { steps.add(0, it) }
                return SkydivePlan(
                    taskId = taskId,
                    rawInstruction = trimmed,
                    agentId = AgentId.PHONE_CONTROL,
                    targetAppName = context.lastAppDisplayName ?: "Active Screen",
                    targetPackage = context.lastOpenedAppPackage,
                    nextContext = context,
                    steps = steps,
                )
            }
        }

        // 7. Sensitivity-gated direct message/social/purchase commands
        if (sensitiveGate != null) {
            return SkydivePlan(
                taskId = taskId,
                rawInstruction = trimmed,
                agentId = AgentId.SECURITY,
                targetAppName = "Security Gate",
                targetPackage = null,
                nextContext = context,
                steps = listOf(
                    sensitiveGate,
                    PlannedStepSpec(
                        label = "Proceed with verified request",
                        targetApp = "SARA Core",
                        action = PlannedStepAction.VerifyScreenContent(summarizeVisibleScreen = false),
                        requiresAccessibility = false,
                    ),
                ),
            )
        }

        return null
    }

    private fun detectSensitivityGate(
        lower: String,
        prefs: SecurityApprovalPreferences,
    ): PlannedStepSpec? {
        if (prefs.confirmBeforeMessages &&
            (lower.contains("send message") || lower.contains("message bhejo") || lower.contains("dm bhejo") ||
                lower.contains("whatsapp message") || lower.contains("send sms"))
        ) {
            return PlannedStepSpec(
                label = "Approve sending message",
                targetApp = "Security Gate",
                action = PlannedStepAction.SensitiveApprovalCheckpoint(
                    category = "Messages",
                    promptMessage = "Confirm sending external message before SARA proceeds.",
                ),
            )
        }
        if (prefs.confirmBeforeSocialActions &&
            (lower.contains("post upload") || lower.contains("comment karo") || lower.contains("like karo") ||
                lower.contains("follow karo") || lower.contains("delete account") || lower.contains("delete post"))
        ) {
            return PlannedStepSpec(
                label = "Approve social / delete action",
                targetApp = "Security Gate",
                action = PlannedStepAction.SensitiveApprovalCheckpoint(
                    category = "Social / Delete",
                    promptMessage = "Confirm social interaction or deletion before SARA proceeds.",
                ),
            )
        }
        if (prefs.confirmBeforePurchases &&
            (lower.contains("buy now") || lower.contains("place order") || lower.contains("pay rs") ||
                lower.contains("upi pay") || lower.contains("make payment") || lower.contains("kharido"))
        ) {
            return PlannedStepSpec(
                label = "Approve purchase / payment action",
                targetApp = "Security Gate",
                action = PlannedStepAction.SensitiveApprovalCheckpoint(
                    category = "Payments",
                    promptMessage = "Confirm payment or purchase workflow before SARA proceeds.",
                ),
            )
        }
        return null
    }

    private fun isContextualPostFollowUp(lower: String): Boolean {
        val mentionsPost = lower.contains("latest post") || lower.contains("first post") ||
            lower.contains("latest reel") || lower.contains("latest video") || lower.contains("uski post")
        val hasPronoun = lower.contains("uski") || lower.contains("uska") ||
            lower.contains("their") || lower.contains("his ") || lower.contains("her ") || lower.contains("first ")
        return mentionsPost && hasPronoun
    }

    private fun extractYouTubeQuery(raw: String): String {
        return raw
            .replace(Regex("(?i)^(hey|hi)?\\s*sara[,:]?\\s*"), "")
            .replace(
                Regex("(?i)\\b(youtube|you tube|kholo|open|aur|par|pe|mein|me|search karo|search|song|gaana|video|play karo|play|chalao|karo)\\b"),
                " ",
            )
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', '.', '?', '!')
    }

    private fun extractInstagramSubject(raw: String): String {
        return raw
            .replace(Regex("(?i)^(hey|hi)?\\s*sara[,:]?\\s*"), "")
            .replace(
                Regex("(?i)\\b(instagram|insta|kholo|open|aur|par|pe|ki|ka|ke|profile|account|search karo|search|find|karo)\\b"),
                " ",
            )
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', '.', '?', '!')
    }

    private fun extractChromeQuery(raw: String): String {
        return raw
            .replace(Regex("(?i)^(hey|hi)?\\s*sara[,:]?\\s*"), "")
            .replace(
                Regex("(?i)\\b(chrome|browser|kholo|open|aur|par|pe|mein|me|search karo|search|summarize karo|summarize|first result|top result|article|karo)\\b"),
                " ",
            )
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', '.', '?', '!')
    }

    private fun extractWhatsAppRecipientAndMessage(raw: String): Pair<String, String> {
        val cleaned = raw
            .replace(Regex("(?i)^(hey|hi)?\\s*sara[,:]?\\s*"), "")
            .trim()
        val hinglish = Regex("(?i)(?:whatsapp(?:\\s+kholo|\\s+open)?(?:\\s+aur|\\s+par|\\s+pe)?)\\s+([\\p{L}0-9 ._-]{2,30}?)\\s+ko\\s+(?:message|msg)?\\s*(?:bhejo|send\\s+karo|karo)?\\s*(.*)$")
            .find(cleaned)
        if (hinglish != null) {
            val person = hinglish.groupValues[1]
                .replace(Regex("(?i)\\b(kholo|open|aur|par|pe|chat|message|msg)\\b"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val body = hinglish.groupValues[2]
                .replace(Regex("(?i)^(message|msg|bhejo|send|ki)\\s+"), "")
                .trim(' ', ',', '.', '?', '!')
            return person to body
        }
        val english = Regex("(?i)(?:send|type)\\s+(?:a\\s+)?(?:whatsapp\\s+)?message\\s+to\\s+([\\p{L}0-9 ._-]{2,30}?)(?:\\s+(?:saying|that|:)\\s*(.+))?$")
            .find(cleaned)
        if (english != null) {
            return english.groupValues[1].trim() to english.groupValues[2].trim()
        }
        return "" to ""
    }

    private fun singleGlobalSystemPlan(
        taskId: String,
        rawInstruction: String,
        targetName: String,
        actionType: GlobalActionType,
        context: SkydiveSessionContext,
    ): SkydivePlan = SkydivePlan(
        taskId = taskId,
        rawInstruction = rawInstruction,
        agentId = AgentId.PHONE_CONTROL,
        targetAppName = targetName,
        targetPackage = null,
        nextContext = context,
        steps = listOf(
            PlannedStepSpec(
                label = "Open $targetName",
                targetApp = "Android System",
                action = PlannedStepAction.GlobalNavAction(actionType),
                requiresAccessibility = true,
            ),
        ),
    )

    private fun isShowMarkersCommand(lower: String): Boolean {
        val mentionsMarkers = lower.contains("marker") || lower.contains("number") || lower.contains("numbers") ||
            lower.contains("label") || lower.contains("grid")
        val showVerb = lower.contains("dikhao") || lower.contains("show") || lower.contains("on") || lower.contains("lagao") || lower.contains("chalu")
        return mentionsMarkers && showVerb
    }

    private fun isHideMarkersCommand(lower: String): Boolean {
        val mentionsMarkers = lower.contains("marker") || lower.contains("number") || lower.contains("numbers") ||
            lower.contains("label") || lower.contains("grid")
        val hideVerb = lower.contains("hatao") || lower.contains("hide") || lower.contains("off") || lower.contains("band") || lower.contains("chhupao")
        return mentionsMarkers && hideVerb
    }

    private fun extractMarkerTapNumber(lower: String): Int? {
        val patterns = listOf(
            Regex("\\b(?:number|no\\.?|#)\\s*(\\d{1,2})\\s*(?:dabao|tap|click|open|kholo|select|karo)?\\b"),
            Regex("\\b(?:tap|click|press|open|dabao)\\s*(?:number|no\\.?|#)?\\s*(\\d{1,2})\\b"),
            Regex("^(\\d{1,2})\\s*(?:dabao|tap|click|kholo|open)$"),
        )
        for (regex in patterns) {
            val match = regex.find(lower)
            val num = match?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (num != null && num in 1..36) return num
        }
        return null
    }

    private fun extractMarkerLongPressNumber(lower: String): Int? {
        if (!lower.contains("long press") && !lower.contains("hold") && !lower.contains("dabaye rakh")) {
            return null
        }
        val num = Regex("\\b(\\d{1,2})\\b").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return num?.takeIf { it in 1..36 }
    }

    private fun extractMarkerTextCommand(raw: String): Pair<Int, String>? {
        val hinglish = Regex("(?i)(?:number|no\\.?|#)?\\s*(\\d{1,2})\\s*(?:par|pe|mein|me)\\s+(.+?)\\s+(?:likho|type karo|bharo|enter karo)$")
            .find(raw.trim())
        if (hinglish != null) {
            val num = hinglish.groupValues[1].toIntOrNull()
            val text = hinglish.groupValues[2].trim()
            if (num != null && num in 1..36 && text.isNotBlank()) return num to text
        }
        val english = Regex("(?i)(?:type|enter|write)\\s+(.+?)\\s+(?:in|on|at)\\s*(?:number|no\\.?|#)?\\s*(\\d{1,2})\\b")
            .find(raw.trim())
        if (english != null) {
            val text = english.groupValues[1].trim()
            val num = english.groupValues[2].toIntOrNull()
            if (num != null && num in 1..36 && text.isNotBlank()) return num to text
        }
        return null
    }

    private fun detectEditorCommand(lower: String): AccessibilityEditorAction? = when {
        lower == "clear text" || lower.contains("text clear karo") || lower.contains("text mitao") || lower == "clear field" ->
            AccessibilityEditorAction.CLEAR_TEXT
        lower == "select all" || lower.contains("select all karo") || lower.contains("sab select karo") ->
            AccessibilityEditorAction.SELECT_ALL
        lower == "copy" || lower == "copy karo" || lower == "copy text" ->
            AccessibilityEditorAction.COPY
        lower == "paste" || lower == "paste karo" || lower == "paste text" ->
            AccessibilityEditorAction.PASTE
        lower == "press enter" || lower == "enter dabao" || lower == "submit dabao" ->
            AccessibilityEditorAction.SUBMIT_ENTER
        else -> null
    }

    private fun extractDirectVoiceDictation(raw: String, lower: String): Pair<String, String?>? {
        if (lower.contains("note likh") || lower.contains("yaad rakh") || lower.contains("code") ||
            lower.contains("kotlin") || lower.contains("python") || lower.contains("application")
        ) {
            return null
        }
        val directType = Regex("(?i)^(?:hey|hi)?\\s*(?:sara[,:]?\\s*)?(?:type|dictate|likho)\\s+(.+)$")
            .find(raw.trim())
        if (directType != null) {
            val text = directType.groupValues[1].trim()
            if (text.isNotBlank()) return text to null
        }
        val fieldHinglish = Regex("(?i)^(?:hey|hi)?\\s*(?:sara[,:]?\\s*)?([\\p{L}0-9 _-]{2,24})\\s+(?:mein|me|par|pe)\\s+(.+?)\\s+(?:likho|type karo|bharo)$")
            .find(raw.trim())
        if (fieldHinglish != null) {
            val hint = fieldHinglish.groupValues[1].trim()
            val text = fieldHinglish.groupValues[2].trim()
            if (hint.isNotBlank() && text.isNotBlank() && !hint.startsWith("number", ignoreCase = true)) {
                return text to hint
            }
        }
        return null
    }

    private fun isCameraPhotoOrCompoundCommand(lower: String): Boolean {
        if (isSaraVisionCommand(lower)) return false
        val mentionsCamera = lower.contains("camera") || lower.contains("camra")
        val wantsCapture = hasCameraCaptureVerb(lower)
        val wantsMin = hasMinimizeVerb(lower)
        if (mentionsCamera && (wantsCapture || wantsMin)) return true
        if ((lower.contains("photo") || lower.contains("selfie") || lower.contains("picture")) && wantsCapture) {
            return true
        }
        return false
    }

    private fun isSaraVisionCommand(lower: String): Boolean {
        if (lower.contains("system camera") || lower.contains("phone camera app")) return false
        if (lower.contains("mere saamne") || lower.contains("saamne kya") || lower.contains("samne kya") ||
            lower.contains("kya dikh raha") || lower.contains("kya dikhai") || lower.contains("background camera") ||
            lower.contains("camera band") || lower.contains("stop camera") || lower.contains("ai vision") ||
            lower.contains("vision kholo") || lower.contains("camera on") || lower.contains("front camera") ||
            lower.contains("back camera") || lower.contains("rear camera")
        ) {
            return true
        }
        return false
    }

    private fun hasCameraCaptureVerb(lower: String): Boolean {
        val hasPhotoWord = lower.contains("photo") || lower.contains("pic") || lower.contains("picture") ||
            lower.contains("selfie") || lower.contains("snap") || lower.contains("shutter") || lower.contains("tasveer")
        val hasTrigger = lower.contains("click") || lower.contains("khich") || lower.contains("kheech") ||
            lower.contains("capture") || lower.contains("take") || lower.contains("shoot") ||
            lower.contains("dabao") || lower.contains("le lo") || lower.contains("lelo")
        return (hasPhotoWord && (hasTrigger || lower.contains("karo") || lower.contains("kro"))) ||
            lower.contains("shutter")
    }

    private fun hasOpenVerb(lower: String): Boolean =
        lower.contains("open") || lower.contains("kholo") || lower.contains("khol") ||
            lower.contains("chalu") || lower.contains("launch") || lower.contains("start")

    private fun hasMinimizeVerb(lower: String): Boolean {
        return lower.contains("minimize") ||
            lower.contains("minimise") ||
            lower.contains("minimum") ||
            lower.contains("chhota karo") ||
            lower.contains("chhota kro") ||
            lower.contains("chota karo") ||
            lower.contains("chota kro") ||
            lower.contains("background me") ||
            lower.contains("background mein") ||
            lower.contains("app band karo") ||
            lower.contains("app band kro")
    }

    private fun extractAppNameFromCompoundMinimize(raw: String): String? {
        val firstClause = raw
            .split(Regex("(?i)\\b(fir|phir|then|uske baad|after that|and)\\b"))
            .firstOrNull()
            ?: return null
        val cleaned = firstClause
            .replace(Regex("(?i)^(hey|hi)?\\s*sara[,:]?\\s*"), "")
            .replace(Regex("(?i)\\b(pahle|pehle|first|please|app|ko|open|kholo|khol|chalu|launch|start|karo|kro|kr|do)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', '.', '?', '!')
        return cleaned.takeIf { it.isNotBlank() && it.length <= 28 }
    }

    private fun extractMinimizeTargetApp(raw: String): String? {
        val cleaned = raw
            .replace(Regex("(?i)^(hey|hi)?\\s*sara[,:]?\\s*"), "")
            .replace(
                Regex("(?i)\\b(minimize|minimise|minimum|chhota|chota|background|me|mein|bhejo|app|ko|is|this|current|active|band|karo|kro|kr|do|fir|phir|then|please)\\b"),
                " ",
            )
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', '.', '?', '!')
        return cleaned.takeIf { it.isNotBlank() && it.length <= 28 }
    }

    private fun resolveKnownPackage(appName: String): String? = when (appName.trim().lowercase(Locale.ROOT)) {
        "youtube" -> PKG_YOUTUBE
        "instagram", "insta" -> PKG_INSTAGRAM
        "chrome" -> PKG_CHROME
        "whatsapp" -> PKG_WHATSAPP
        else -> null
    }

    private fun extractSwipeDirection(lower: String): SwipeDir? {
        if (!lower.contains("swipe")) return null
        return when {
            lower.contains("left") || lower.contains("baay") || lower.contains("bay") -> SwipeDir.LEFT
            lower.contains("right") || lower.contains("daay") || lower.contains("day") -> SwipeDir.RIGHT
            lower.contains("up") || lower.contains("upar") -> SwipeDir.UP
            lower.contains("down") || lower.contains("neeche") || lower.contains("niche") -> SwipeDir.DOWN
            else -> null
        }
    }

    companion object {
        const val PKG_YOUTUBE = "com.google.android.youtube"
        const val PKG_INSTAGRAM = "com.instagram.android"
        const val PKG_CHROME = "com.android.chrome"
        const val PKG_WHATSAPP = "com.whatsapp"
        const val ACTION_STILL_IMAGE_CAMERA = "android.media.action.STILL_IMAGE_CAMERA"
    }
}
