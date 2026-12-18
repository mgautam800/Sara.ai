package com.example.core.engine

import com.example.capture.ScreenCaptureManager
import com.example.core.model.AgentId

enum class CameraVisionSubAction {
    OPEN_LIVE,
    OPEN_FRONT,
    OPEN_BACK,
    START_BACKGROUND,
    SWITCH_LENS,
    STOP_CAMERA,
    ASK_SCENE,
}

enum class CommandIntentType {
    SCREENSHOT,
    CAMERA_VISION,
    PHONE_CONTROL,
    MEMORY_SAVE,
    MEMORY_QUERY,
    DIAGNOSTICS,
    SELF_HEAL,
    SELF_UPDATE,
    AUTONOMOUS_FEATURE_SYNTHESIS,
    WEB_QUERY,
    GOOGLE_RESEARCH,
    CODING,
    FORM_FILL,
    BUSINESS_TASK,
    CONVERSATION,
}

data class ClassifiedCommand(
    val rawCommand: String,
    val intentType: CommandIntentType,
    val suggestedAgent: AgentId,
    val memorySaveDraft: String? = null,
    val webSearchQuery: String? = null,
    val cameraVisionSubAction: CameraVisionSubAction? = null,
)

class CommandClassifier(
    private val screenCaptureManager: ScreenCaptureManager? = null,
) {

    fun classify(rawCommand: String): ClassifiedCommand {
        val trimmed = rawCommand.trim()
        val lower = trimmed.lowercase()

        // 1. Screenshot intent MUST always be intercepted before AI chatbot routing
        val isScreenshot = screenCaptureManager?.isScreenshotCommand(trimmed)
            ?: isScreenshotFallback(lower)
        if (isScreenshot) {
            return ClassifiedCommand(
                rawCommand = trimmed,
                intentType = CommandIntentType.SCREENSHOT,
                suggestedAgent = AgentId.VISION,
            )
        }

        // 1b. SARA Inbuilt AI Camera & Live Vision intent (Front, Back, Background, Visual Q&A)
        classifyCameraVision(lower)?.let { subAction ->
            return ClassifiedCommand(
                rawCommand = trimmed,
                intentType = CommandIntentType.CAMERA_VISION,
                suggestedAgent = AgentId.VISION,
                cameraVisionSubAction = subAction,
            )
        }

        // 2. Self-Healing & Auto-Repair intent
        if (isSelfHealCommand(lower)) {
            return ClassifiedCommand(
                rawCommand = trimmed,
                intentType = CommandIntentType.SELF_HEAL,
                suggestedAgent = AgentId.SECURITY,
            )
        }

        // 2b. Autonomous Self-Update intent
        if (lower.contains("self update") || lower.contains("auto update") || lower.contains("apne aap ko update") ||
            lower.contains("apne aap update") || lower.contains("automatic update") || lower.contains("sara update")
        ) {
            return ClassifiedCommand(
                rawCommand = trimmed,
                intentType = CommandIntentType.SELF_UPDATE,
                suggestedAgent = AgentId.SECURITY,
            )
        }

        // 2c. Autonomous Feature Synthesis / Dynamic Feature Addition intent
        if (lower.contains("feature add") || lower.contains("features add") || lower.contains("feature jodo") ||
            lower.contains("feature banao") || lower.contains("features jodo") || lower.contains("naye feature") ||
            lower.contains("naya feature") || lower.contains("apne aap mein add")
        ) {
            return ClassifiedCommand(
                rawCommand = trimmed,
                intentType = CommandIntentType.AUTONOMOUS_FEATURE_SYNTHESIS,
                suggestedAgent = AgentId.DEVELOPER,
            )
        }

        // 3. Diagnostics / Health Check
        if (lower.contains("health check") || lower.contains("diagnostic") ||
            lower.contains("sara status") || lower.contains("service check")
        ) {
            return ClassifiedCommand(
                rawCommand = trimmed,
                intentType = CommandIntentType.DIAGNOSTICS,
                suggestedAgent = AgentId.SECURITY,
            )
        }

        // 3. Explicit Note Taking / Memory Save ("note likho", "remember this", "yaad rakhna")
        if (lower.startsWith("remember ") || lower.contains("yaad rakh") ||
            lower.contains("note likh") || lower.contains("likh lo") ||
            lower.contains("save this") || lower.contains("save note") ||
            lower.contains("memory mein save") || lower.contains("note save karo")
        ) {
            val draft = extractMemoryDraft(trimmed)
            return ClassifiedCommand(
                rawCommand = trimmed,
                intentType = CommandIntentType.MEMORY_SAVE,
                suggestedAgent = AgentId.PERSONAL_ASSISTANT,
                memorySaveDraft = draft,
            )
        }

        // 4. Memory Query
        if (lower.contains("remember about") || lower.contains("what did i save") ||
            lower.contains("kya yaad hai") || lower.contains("memory dikhao") ||
            lower.contains("my notes") || lower.contains("mere notes")
        ) {
            return ClassifiedCommand(
                rawCommand = trimmed,
                intentType = CommandIntentType.MEMORY_QUERY,
                suggestedAgent = AgentId.PERSONAL_ASSISTANT,
            )
        }

        // 5. Phone Control, Settings, Uninstall/Download APK, Installed Apps Monitor, Unlock Query
        if (isPhoneControlCommand(lower)) {
            return ClassifiedCommand(
                rawCommand = trimmed,
                intentType = CommandIntentType.PHONE_CONTROL,
                suggestedAgent = if (lower.contains("unlock")) AgentId.SECURITY else AgentId.PHONE_CONTROL,
            )
        }

        // 6. Direct YouTube / URL / Explicit "search ..." launch
        if (lower.contains("youtube") || lower.contains("you tube") ||
            lower.startsWith("search ") || lower.contains("http://") || lower.contains("https://")
        ) {
            return ClassifiedCommand(
                rawCommand = trimmed,
                intentType = CommandIntentType.WEB_QUERY,
                suggestedAgent = AgentId.WEB_RESEARCH,
            )
        }

        // 7. Google Research on Company / Person ("Google par ... find karo / ke baare me batao")
        if (lower.contains("google") || lower.contains("company") ||
            lower.contains("insaan") || lower.contains("person") ||
            lower.contains("founder") || lower.contains("ceo") ||
            lower.contains("find karo") || lower.contains("research") ||
            lower.contains("ke baare me") || lower.contains("ke bare me") ||
            lower.contains("biography")
        ) {
            return ClassifiedCommand(
                rawCommand = trimmed,
                intentType = CommandIntentType.GOOGLE_RESEARCH,
                suggestedAgent = AgentId.WEB_RESEARCH,
                webSearchQuery = extractGoogleSearchQuery(trimmed),
            )
        }

        // 8. Coding tasks
        val hasProgrammingLanguage = lower.contains("kotlin") || lower.contains("python") ||
            lower.contains("java") || lower.contains("html") || lower.contains("compose") || lower.contains("sql")
        val hasCodingVerb = lower.contains("likh") || lower.contains("write") ||
            lower.contains("banao") || lower.contains("create") || lower.contains("fix") ||
            lower.contains("generate") || lower.contains("example")
        if (lower.contains("code") || lower.contains("coding") || lower.contains("programming") ||
            lower.contains("bug") || lower.contains("error") || lower.contains("script") ||
            lower.contains("function") || (hasProgrammingLanguage && hasCodingVerb)
        ) {
            return ClassifiedCommand(
                rawCommand = trimmed,
                intentType = CommandIntentType.CODING,
                suggestedAgent = AgentId.DEVELOPER,
            )
        }

        // 9. Form Filling / Document / Application Drafting
        if (lower.contains("form fill") || lower.contains("form bhar") ||
            lower.contains("application likh") || lower.contains("biodata") ||
            lower.contains("resume") || lower.contains("draft")
        ) {
            return ClassifiedCommand(
                rawCommand = trimmed,
                intentType = CommandIntentType.FORM_FILL,
                suggestedAgent = AgentId.PERSONAL_ASSISTANT,
            )
        }

        // 10. Business / Shop / Finance tasks
        if (lower.contains("shop") || lower.contains("repair") || lower.contains("invoice") ||
            lower.contains("customer") || lower.contains("sale") || lower.contains("profit") ||
            lower.contains("expense") || lower.contains("budget") || lower.contains("emi")
        ) {
            val agent = if (lower.contains("expense") || lower.contains("budget") || lower.contains("emi")) {
                AgentId.FINANCE
            } else {
                AgentId.BUSINESS_MANAGER
            }
            return ClassifiedCommand(
                rawCommand = trimmed,
                intentType = CommandIntentType.BUSINESS_TASK,
                suggestedAgent = agent,
            )
        }

        // 11. General AI Conversation (Hindi / Hinglish / English)
        val agent = when {
            lower.contains("security") || lower.contains("privacy") || lower.contains("permission") ->
                AgentId.SECURITY
            else -> AgentId.PERSONAL_ASSISTANT
        }
        return ClassifiedCommand(
            rawCommand = trimmed,
            intentType = CommandIntentType.CONVERSATION,
            suggestedAgent = agent,
        )
    }

    private fun isPhoneControlCommand(lower: String): Boolean {
        return (lower.contains("unlock") && (lower.contains("mobile") || lower.contains("phone") || lower.contains("screen"))) ||
            lower.contains("uninstall") ||
            ((lower.contains("apk") || lower.contains("app")) && (lower.contains("download") || lower.contains("install"))) ||
            lower.contains("installed apps") || lower.contains("all app") || lower.contains("apps monitor") ||
            lower.contains("app monitor") || lower.contains("kitne app") ||
            lower.contains("torch") || lower.contains("flashlight") || lower.contains("flash light") ||
            lower.contains("battery") || lower.contains("charging") || lower.contains("charge kitna") ||
            lower.contains("internet status") || lower.contains("network status") ||
            lower.contains("wifi connected") || lower.contains("online hai") ||
            lower.contains("bluetooth") ||
            ((lower.contains("wifi") || lower.contains("wi-fi")) &&
                (lower.contains("on") || lower.contains("off") || lower.contains("chalu") || lower.contains("band") || lower.contains("kholo") || lower.contains("open"))) ||
            lower.contains("brightness") || lower.contains("auto rotate") || lower.contains("dark mode") ||
            lower.contains("hotspot") || lower.contains("mobile data") || lower.contains("airplane mode") ||
            lower.contains("location settings") || lower.contains("gps on") || lower.contains("gps off") || lower.contains("gps kholo") ||
            lower.contains("next song") || lower.contains("next track") || lower.contains("agla gaana") ||
            lower.contains("previous song") || lower.contains("previous track") || lower.contains("pichhla gaana") ||
            lower.contains("pause music") || lower.contains("music pause") || lower.contains("gaana roko") ||
            lower.contains("play music") || lower.contains("resume music") || lower.contains("gaana chalao") ||
            lower.contains("stop music") || lower.contains("music band") ||
            lower.contains("silent mode") || lower.contains("phone silent") || lower.contains("vibrate mode") ||
            lower.contains("ring mode") || lower.contains("do not disturb") || lower.contains("dnd") ||
            lower.contains("factory reset") ||
            (lower.contains("lock") && (lower.contains("screen") || lower.contains("phone") || lower.contains("mobile"))) ||
            lower.contains("switch off") || lower.contains("power off") || lower.contains("shutdown") ||
            lower.contains("reboot") || lower.contains("restart") ||
            lower.contains("volume") || lower.contains("awaz") || lower.contains("mute") || lower.contains("silent") ||
            lower.contains("play store") || lower.contains("playstore") ||
            lower.contains("settings") || lower.contains("setting") ||
            lower.contains("camera") || lower.contains("dialer") ||
            lower.startsWith("call ") || lower.contains("phone lagao") ||
            lower.contains("alarm") || lower.contains("kholo") ||
            lower.startsWith("open ") || lower.startsWith("launch ") || lower.startsWith("start ")
    }

    private fun extractMemoryDraft(raw: String): String {
        return raw
            .replace(Regex("(?i)^(hey|hi)?\\s*sara[,:]?\\s*"), "")
            .replace(
                Regex("(?i)^(remember|yaad rakhna|yaad rakho|note likho|note likh lo|likh lo aur yaad rakho|likh lo|save this|save note|memory mein save karo|note save karo)\\s*(that|ki|:|-)?\\s*"),
                "",
            )
            .trim()
            .ifBlank { raw }
    }

    private fun extractGoogleSearchQuery(raw: String): String {
        return raw
            .replace(Regex("(?i)\\b(hey|hi|sara|google par|google pe|google|find karo|search karo|ke baare me batao|ke bare me batao|research karo|batao|mujhe)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', '.', '?', '!')
            .ifBlank { raw.trim() }
    }

    private fun isSelfHealCommand(lower: String): Boolean {
        return listOf(
            "self heal",
            "self-heal",
            "auto heal",
            "self repair",
            "system repair",
            "apne error",
            "apna error",
            "error sudhar",
            "errors sudhar",
            "error fix",
            "errors fix",
            "khud ko sudhar",
            "khud ko repair",
            "auto fix",
        ).any { lower.contains(it) }
    }

    private fun classifyCameraVision(lower: String): CameraVisionSubAction? {
        if (lower.contains("system camera") || lower.contains("phone camera app")) {
            return null
        }

        val mentionsCamera = lower.contains("camera") || lower.contains("camra")
        val wantsStop = lower.contains("band") || lower.contains("stop") || lower.contains("off") || lower.contains("close")
        if (mentionsCamera && wantsStop) {
            return CameraVisionSubAction.STOP_CAMERA
        }

        val wantsSwitch = lower.contains("switch") || lower.contains("palto") || lower.contains("change") || lower.contains("flip")
        if (mentionsCamera && wantsSwitch) {
            return CameraVisionSubAction.SWITCH_LENS
        }

        if (lower.contains("background camera") || (mentionsCamera && lower.contains("background"))) {
            return CameraVisionSubAction.START_BACKGROUND
        }

        val wantsOpen = lower.contains("on") || lower.contains("chalu") || lower.contains("kholo") ||
            lower.contains("khol") || lower.contains("open") || lower.contains("start") || lower.contains("launch")
        if (lower.contains("front camera") || lower.contains("selfie camera")) {
            return if (lower.contains("kya") || lower.contains("batao") || lower.contains("dekh") || lower.contains("what")) {
                CameraVisionSubAction.ASK_SCENE
            } else {
                CameraVisionSubAction.OPEN_FRONT
            }
        }
        if (lower.contains("back camera") || lower.contains("rear camera")) {
            return if (lower.contains("kya") || lower.contains("batao") || lower.contains("dekh") || lower.contains("what")) {
                CameraVisionSubAction.ASK_SCENE
            } else {
                CameraVisionSubAction.OPEN_BACK
            }
        }

        if (lower.contains("mere saamne") || lower.contains("saamne kya") || lower.contains("samne kya") ||
            lower.contains("kya dikh raha") || lower.contains("kya dikhai") || lower.contains("camera mein kya") ||
            lower.contains("camera me kya") || lower.contains("is mobile ki jaankari") || lower.contains("is phone ki jaankari") ||
            lower.contains("yahan kya likha") || lower.contains("kya likha hai") || lower.contains("translate this") ||
            lower.contains("what is in front") || lower.contains("what do you see") || lower.contains("scan document") ||
            lower.contains("read this text")
        ) {
            return CameraVisionSubAction.ASK_SCENE
        }

        val wantsPhotoClick = lower.contains("photo") || lower.contains("pic") || lower.contains("tasveer") ||
            lower.contains("shutter") || lower.contains("khich") || lower.contains("kheech") || lower.contains("click")
        if ((mentionsCamera || lower.contains("ai vision") || lower.contains("camera vision")) &&
            wantsOpen && !wantsPhotoClick
        ) {
            return CameraVisionSubAction.OPEN_LIVE
        }

        return null
    }

    private fun isScreenshotFallback(lower: String): Boolean {
        return listOf(
            "screenshot lo",
            "screen shot lo",
            "screen ka photo lo",
            "screen ki photo lo",
            "current screen capture karo",
            "screen capture karo",
            "is screen ko save karo",
            "take a screenshot",
            "capture screenshot",
            "screenshot",
            "स्क्रीनशॉट",
        ).any { lower.contains(it) }
    }
}
