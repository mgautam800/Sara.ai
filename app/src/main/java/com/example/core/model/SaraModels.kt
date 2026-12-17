package com.example.core.model

enum class LanguageMode(
    val displayName: String,
    val nativeLabel: String,
    val speechLocaleTag: String,
    val sampleGreeting: String,
) {
    HINGLISH("Hinglish", "Hinglish (Mixed)", "hi-IN", "Namaste! SARA ready hai — boliye ya command likhiye."),
    HINDI("Hindi", "हिन्दी", "hi-IN", "नमस्ते! सारा तैयार है — बोलिए या कमांड लिखिए।"),
    ENGLISH("English", "English (IN)", "en-IN", "SARA is ready. Speak or type any command to begin."),
    AUTO("Auto Detect", "Hindi • English • Hinglish", "hi-IN", "SARA ready! Speak in Hindi, English, or Hinglish."),
}

enum class OperatingMode(
    val title: String,
    val subtitle: String,
    val badge: String,
) {
    AUTO(
        title = "Auto Switch",
        subtitle = "Automatically uses Online AI when internet is active, and Offline Local mode without internet.",
        badge = "AUTO",
    ),
    ONLINE(
        title = "Online AI",
        subtitle = "Uses Gemini AI + device actions when internet is connected.",
        badge = "ONLINE",
    ),
    OFFLINE(
        title = "Offline Local",
        subtitle = "Runs on-device commands only with zero network traffic.",
        badge = "OFFLINE",
    ),
}

enum class EffectiveRunMode(val badge: String) {
    ONLINE("ONLINE AI"),
    OFFLINE("OFFLINE LOCAL"),
}

enum class AssistantState(val label: String) {
    STANDBY("READY"),
    LISTENING("LISTENING..."),
    THINKING("WORKING..."),
    SPEAKING("SPEAKING..."),
    STOPPED("STOPPED"),
}

enum class VoiceGender(val label: String) {
    FEMALE("Female"),
    MALE("Male"),
}

enum class AgentId {
    PHONE_CONTROL,
    WEB_RESEARCH,
    SOCIAL_MEDIA,
    BUSINESS_MANAGER,
    SECURITY,
    DEVELOPER,
    VISION,
    FINANCE,
    PERSONAL_ASSISTANT,
}

enum class ModuleStatus(val label: String) {
    FOUNDATION_READY("Active"),
    SCHEDULED("Planned"),
}

data class AgentSpec(
    val id: AgentId,
    val title: String,
    val subtitle: String,
    val targetPhase: String,
    val status: ModuleStatus,
    val responsibilities: List<String>,
    val securityBoundaries: List<String>,
)

data class QuickCommand(
    val id: String,
    val title: String,
    val phrase: String,
    val languageTag: String,
    val targetAgent: AgentId,
)

data class SystemTelemetry(
    val batteryPercent: Int = -1,
    val isCharging: Boolean = false,
    val batteryHealthLabel: String = "Checking...",
)

data class PhaseMilestone(
    val number: Int,
    val title: String,
    val summary: String,
    val isCompleted: Boolean = false,
    val isActive: Boolean = false,
)

data class CommandHistoryItem(
    val id: Long,
    val command: String,
    val response: String,
    val agentId: AgentId,
    val runMode: EffectiveRunMode,
    val isError: Boolean = false,
)

object SaraPhaseRegistry {

    val agents: List<AgentSpec> = listOf(
        AgentSpec(
            id = AgentId.PHONE_CONTROL,
            title = "Phone Control Agent",
            subtitle = "Apps, settings shortcuts, flashlight, battery, volume & alarms",
            targetPhase = "Active Now",
            status = ModuleStatus.FOUNDATION_READY,
            responsibilities = listOf(
                "Launch installed applications via PackageManager",
                "Open Android Settings shortcuts, camera, and dialer",
                "Toggle flashlight torch and adjust device volume",
                "Set alarms and read live battery & network status",
            ),
            securityBoundaries = listOf(
                "Never bypass device lock security or PIN screens",
                "Never place calls silently — always opens system Dialer",
                "Explain unsupported system operations transparently",
            ),
        ),
        AgentSpec(
            id = AgentId.WEB_RESEARCH,
            title = "Browser & Web Agent",
            subtitle = "Web search, YouTube & Play Store search, Online AI research",
            targetPhase = "Active (Online) / Phase 5",
            status = ModuleStatus.FOUNDATION_READY,
            responsibilities = listOf(
                "Open websites and search Google, YouTube, and Play Store via Android intents",
                "Summarize pages and research companies or people via Online Gemini AI",
            ),
            securityBoundaries = listOf(
                "Never fabricate search results or citations",
                "Auto-switches cleanly to Offline mode when disconnected",
            ),
        ),
        AgentSpec(
            id = AgentId.SOCIAL_MEDIA,
            title = "Social Media Agent",
            subtitle = "Navigate supported social apps, search profiles & view content",
            targetPhase = "Phase 3/5 (Accessibility)",
            status = ModuleStatus.SCHEDULED,
            responsibilities = listOf(
                "Open supported social apps and locate profiles or posts via Accessibility UI nodes",
                "Observe screen results before confirming navigation steps",
            ),
            securityBoundaries = listOf(
                "Always ask confirmation before posting, liking, following, or sending messages",
                "Never bypass login screens, 2FA, or CAPTCHAs",
            ),
        ),
        AgentSpec(
            id = AgentId.BUSINESS_MANAGER,
            title = "Business Agent",
            subtitle = "Business research, planning, reminders & productivity workflows",
            targetPhase = "Phase 6/7 (AI Assist Ready)",
            status = ModuleStatus.SCHEDULED,
            responsibilities = listOf(
                "Draft customer replies, business plans, repair quotes, and reminders",
                "Structured local productivity records in Room database",
            ),
            securityBoundaries = listOf(
                "Encrypt sensitive business and customer records locally",
                "Never send external client messages without user confirmation",
            ),
        ),
        AgentSpec(
            id = AgentId.SECURITY,
            title = "Security Agent",
            subtitle = "Permission monitoring, emergency STOP & audit protection",
            targetPhase = "Active (Core) / Phase 8",
            status = ModuleStatus.FOUNDATION_READY,
            responsibilities = listOf(
                "Immediate Emergency Stop across voice, speech, and automation tasks",
                "Monitor Android permissions, background services, and action audit logs",
                "Enforce confirmation gates before sensitive actions",
            ),
            securityBoundaries = listOf(
                "Never store plaintext passwords, OTPs, or authentication tokens",
                "Never bypass system lock screens, biometrics, or CAPTCHAs",
            ),
        ),
        AgentSpec(
            id = AgentId.DEVELOPER,
            title = "Developer Agent",
            subtitle = "Code explanation, bug diagnosis & development assistance",
            targetPhase = "Online AI Active / Phase 6",
            status = ModuleStatus.FOUNDATION_READY,
            responsibilities = listOf(
                "Explain code, debug errors, and draft unit tests via Online Gemini AI",
                "Inspect project architecture and diagnostics reports",
            ),
            securityBoundaries = listOf(
                "Never execute untrusted AI-generated code or arbitrary shell commands",
                "Require explicit confirmation for sensitive repository actions",
            ),
        ),
        AgentSpec(
            id = AgentId.VISION,
            title = "Vision Agent",
            subtitle = "CameraX OCR, QR scanning, PCB & component assistance",
            targetPhase = "Phase 6",
            status = ModuleStatus.SCHEDULED,
            responsibilities = listOf(
                "OCR text extraction, QR scanning, and document capture",
                "Mobile component identification and PCB analysis assistance",
            ),
            securityBoundaries = listOf(
                "Request camera or photo picker access only when triggered by user",
                "Use zero-permission Android Photo Picker for media selection",
            ),
        ),
        AgentSpec(
            id = AgentId.FINANCE,
            title = "Finance Agent",
            subtitle = "Expenses, income, budgets, EMI reminders & CSV export",
            targetPhase = "Phase 4/6",
            status = ModuleStatus.SCHEDULED,
            responsibilities = listOf(
                "Track income, spending categories, bills, and savings goals",
                "Schedule EMI reminders and generate monthly business reports",
            ),
            securityBoundaries = listOf(
                "No unauthorized banking operations or automatic payments",
                "Never request banking PINs, passwords, or OTPs",
            ),
        ),
        AgentSpec(
            id = AgentId.PERSONAL_ASSISTANT,
            title = "Personal Assistant Agent",
            subtitle = "Alarms, daily guidance & multilingual Q&A",
            targetPhase = "Active (Alarms/AI) / Phase 6",
            status = ModuleStatus.FOUNDATION_READY,
            responsibilities = listOf(
                "Set alarms and answer daily queries in Hindi, Hinglish, or English",
                "Persistent notes, calendar & approved memory scheduled in Phase 4/6",
            ),
            securityBoundaries = listOf(
                "Ask consent before persisting sensitive personal facts",
                "Support full user-controlled memory editing and deletion",
            ),
        ),
    )

    val quickCommands: List<QuickCommand> = listOf(
        QuickCommand(
            id = "cmd_note_memory",
            title = "Note + Yaad Rakho",
            phrase = "Note likho aur yaad rakho: Kal subah 10 baje client call hai",
            languageTag = "Hinglish",
            targetAgent = AgentId.PERSONAL_ASSISTANT,
        ),
        QuickCommand(
            id = "cmd_coding",
            title = "Coding",
            phrase = "Kotlin mein ek clean Countdown Timer function ka code likho",
            languageTag = "Hinglish",
            targetAgent = AgentId.DEVELOPER,
        ),
        QuickCommand(
            id = "cmd_google_research",
            title = "Google Research",
            phrase = "Google par Nothing Technology company aur Carl Pei ke baare me batao",
            languageTag = "Hinglish",
            targetAgent = AgentId.WEB_RESEARCH,
        ),
        QuickCommand(
            id = "cmd_form_fill",
            title = "Form Fill",
            phrase = "Ek job leave application form fill karke draft banao",
            languageTag = "Hinglish",
            targetAgent = AgentId.PERSONAL_ASSISTANT,
        ),
        QuickCommand(
            id = "cmd_screenshot",
            title = "Screenshot",
            phrase = "SARA screenshot lo",
            languageTag = "Hinglish",
            targetAgent = AgentId.VISION,
        ),
        QuickCommand(
            id = "cmd_apps_monitor",
            title = "All Apps",
            phrase = "Installed apps dikhao",
            languageTag = "Hinglish",
            targetAgent = AgentId.PHONE_CONTROL,
        ),
    )

    val phases: List<PhaseMilestone> = listOf(
        PhaseMilestone(1, "Compose Architecture & Settings", "JARVIS UI, 10-screen Navigation, Live Task Panel & Settings Hubs", isCompleted = true, isActive = true),
        PhaseMilestone(2, "Voice Recognition & TTS", "SpeechRecognizer, TextToSpeech, Hindi/Hinglish/English & Foreground Service"),
        PhaseMilestone(3, "AccessibilityService & Onboarding", "UI node tree inspection, gestures & explicit Accessibility permission flow"),
        PhaseMilestone(4, "Screen Capture & Understanding", "Consent-gated MediaProjection + Vision UI element recognition"),
        PhaseMilestone(5, "Action Planner & Verified Automation", "Step-by-step execution, screen verification & safe recovery"),
        PhaseMilestone(6, "AI Orchestration & Agents", "Online/Offline AI adapters + 9 specialized agents"),
        PhaseMilestone(7, "Room Memory & Task History", "Encrypted sensitive memory, history, retention & export"),
        PhaseMilestone(8, "Security & Optimization", "Audit logs, approval gates, Robolectric & performance verification"),
        PhaseMilestone(9, "Debug APK Release", "Verified debug APK for Nothing Phone 1 (Android 15)"),
    )
}
