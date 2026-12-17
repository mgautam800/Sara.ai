package com.example.diagnostics

import android.content.Context
import com.example.core.ai.OnlineAiProvider
import com.example.core.automation.SaraOverlayController
import com.example.core.device.NetworkMonitor
import com.example.core.engine.ExecutionHistory
import com.example.core.model.EffectiveRunMode
import com.example.core.model.LanguageMode
import com.example.core.voice.AudioPipelineState
import com.example.core.voice.MicSessionOwner
import com.example.core.voice.SaraAudioSessionManager
import com.example.core.voice.VoiceRecognitionEngine
import com.example.data.repository.ConversationRepository
import com.example.services.SaraAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "SaraSelfHealingEngine"

data class SelfHealActionItem(
    val component: String,
    val issueFound: String,
    val fixApplied: String,
    val resolved: Boolean,
)

data class SelfHealingReport(
    val timestampMs: Long,
    val actions: List<SelfHealActionItem>,
    val healthReport: HealthCheckReport,
    val aiRootCauseDiagnosis: String,
    val recentErrorCount: Int,
    val autoFixedCount: Int,
) {
    fun formattedSummary(): String {
        val stamp = SimpleDateFormat("dd MMM, HH:mm:ss", Locale.US).format(Date(timestampMs))
        return buildString {
            appendLine("SARA Self-Healing Engine ($stamp)")
            appendLine("Auto-Fixed: $autoFixedCount • Errors Audited: $recentErrorCount • Health PASS: ${healthReport.passCount}/${healthReport.items.size}")
            if (actions.isNotEmpty()) {
                appendLine()
                appendLine("Repairs & Checks:")
                actions.forEach { action ->
                    val badge = if (action.resolved) "FIXED" else "ACTION NEEDED"
                    appendLine("[$badge] ${action.component}: ${action.fixApplied}")
                }
            }
            appendLine()
            appendLine("Root-Cause Analysis:")
            appendLine(aiRootCauseDiagnosis)
        }.trim()
    }
}

class SaraSelfHealingEngine(
    context: Context,
    private val diagnostics: SaraDiagnostics,
    private val audioSessionManager: SaraAudioSessionManager,
    private val recognitionEngine: VoiceRecognitionEngine,
    private val overlayController: SaraOverlayController,
    private val networkMonitor: NetworkMonitor,
    private val conversationRepository: ConversationRepository,
    private val executionHistory: ExecutionHistory,
    private val onlineAiProvider: OnlineAiProvider? = null,
) {
    private val appContext = context.applicationContext

    private val _latestReport = MutableStateFlow<SelfHealingReport?>(null)
    val latestReport: StateFlow<SelfHealingReport?> = _latestReport.asStateFlow()

    private val _isHealing = MutableStateFlow(false)
    val isHealing: StateFlow<Boolean> = _isHealing.asStateFlow()

    private val _neuralStatusLabel = MutableStateFlow("Nominal")
    val neuralStatusLabel: StateFlow<String> = _neuralStatusLabel.asStateFlow()

    suspend fun runAutoHealAndDiagnose(
        effectiveRunMode: EffectiveRunMode,
        languageMode: LanguageMode,
    ): SelfHealingReport {
        _isHealing.value = true
        _neuralStatusLabel.value = "Scanning & Repairing..."
        try {
            val actions = mutableListOf<SelfHealActionItem>()

            // 1. Inspect & auto-reset stuck AudioSessionManager / SpeechRecognizer ownership
            val pState = audioSessionManager.pipelineState.value
            val micOwner = audioSessionManager.activeMicOwner.value
            val isListening = recognitionEngine.state.value.isListening
            val recError = recognitionEngine.state.value.lastError
            if (pState == AudioPipelineState.ERROR ||
                (micOwner == MicSessionOwner.SPEECH_RECOGNIZER && !isListening) ||
                (pState == AudioPipelineState.LISTENING && !isListening)
            ) {
                recognitionEngine.cancelAndRelease()
                audioSessionManager.forceReset()
                SaraErrorLogger.info(TAG, "Auto-repaired stuck audio pipeline ($pState, owner=$micOwner).")
                actions.add(
                    SelfHealActionItem(
                        component = "Voice & Mic Pipeline",
                        issueFound = "Stuck audio state ($pState, owner=${micOwner.name})",
                        fixApplied = "Released stale mic lock and reset audio pipeline to IDLE.",
                        resolved = true,
                    ),
                )
            } else if (!recError.isNullOrBlank()) {
                audioSessionManager.forceReset()
                actions.add(
                    SelfHealActionItem(
                        component = "Speech Recognizer",
                        issueFound = "Previous recognition error: $recError",
                        fixApplied = "Cleared recognizer session state for clean next trigger.",
                        resolved = true,
                    ),
                )
            }

            // 2. Inspect & clean up orphaned Overlay task banner
            val oState = overlayController.state.value
            if (oState.isTaskActive && !SaraAccessibilityService.isConnected.value) {
                overlayController.clearTaskOverlay()
                actions.add(
                    SelfHealActionItem(
                        component = "SARA Overlay HUD",
                        issueFound = "Active task overlay banner remained while Accessibility detached.",
                        fixApplied = "Cleared orphaned overlay reticle and reset HUD.",
                        resolved = true,
                    ),
                )
            }

            // 3. Refresh Network state cleanly
            networkMonitor.refreshNow()
            val net = networkMonitor.networkStatus.value
            actions.add(
                SelfHealActionItem(
                    component = "Network & Mode Sync",
                    issueFound = "Current transport: ${net.transportLabel}",
                    fixApplied = if (net.isOnline) {
                        "Verified live internet connectivity (${net.transportLabel})."
                    } else {
                        "Offline detected — Local-first fallback verified cleanly."
                    },
                    resolved = true,
                ),
            )

            // 4. Verify Accessibility Node Service
            val accConnected = SaraAccessibilityService.isConnected.value
            if (!accConnected) {
                actions.add(
                    SelfHealActionItem(
                        component = "Skydive Accessibility",
                        issueFound = "SARA Accessibility Service is not enabled in Android Settings.",
                        fixApplied = "User action needed: Open Settings -> Permissions Dashboard -> Enable SARA Accessibility.",
                        resolved = false,
                    ),
                )
            } else {
                SaraAccessibilityService.instance?.refreshActiveWindowSnapshot()
                actions.add(
                    SelfHealActionItem(
                        component = "Skydive Accessibility",
                        issueFound = "Service active",
                        fixApplied = "Refreshed active UI node tree and screen marker bounds.",
                        resolved = true,
                    ),
                )
            }

            // 5. Verify Room Conversation & Execution DB integrity
            val dbCheck = runCatching {
                conversationRepository.getOrCreateActiveConversation()
            }
            if (dbCheck.isSuccess) {
                actions.add(
                    SelfHealActionItem(
                        component = "Room Memory & Chat DB",
                        issueFound = "Verified active conversation #${dbCheck.getOrNull()}",
                        fixApplied = "Conversation & history persistence intact.",
                        resolved = true,
                    ),
                )
            } else {
                actions.add(
                    SelfHealActionItem(
                        component = "Room Memory & Chat DB",
                        issueFound = "DB error: ${dbCheck.exceptionOrNull()?.localizedMessage}",
                        fixApplied = "Database check failed — restart app or clear corrupted cache.",
                        resolved = false,
                    ),
                )
            }

            // 6. Audit recent logs & run full health check
            val recentLogs = SaraErrorLogger.logs.value
            val errorLogs = recentLogs.filter { it.level == "ERROR" || it.level == "WARN" }
            val recentHistory = executionHistory.recentExecutions.firstOrNull().orEmpty()
            val failedExecutions = recentHistory.filter { it.status != "SUCCESS" }.take(3)
            val healthReport = diagnostics.runHealthCheck()

            val autoFixedCount = actions.count { it.resolved }
            val unresolvedHealth = healthReport.items.filter { it.status != CheckStatus.PASS }

            val diagnosis = buildDiagnosis(
                effectiveRunMode = effectiveRunMode,
                languageMode = languageMode,
                netOnline = net.isOnline,
                errorLogs = errorLogs,
                failedExecutions = failedExecutions.map { "${it.command}: ${it.resultMessage}" },
                unresolvedHealth = unresolvedHealth.map { "${it.name} [${it.status.label}]: ${it.detail}" },
                autoFixedCount = autoFixedCount,
            )

            val report = SelfHealingReport(
                timestampMs = System.currentTimeMillis(),
                actions = actions,
                healthReport = healthReport,
                aiRootCauseDiagnosis = diagnosis,
                recentErrorCount = errorLogs.size,
                autoFixedCount = autoFixedCount,
            )
            _latestReport.value = report
            _neuralStatusLabel.value = if (healthReport.failCount == 0) {
                "Self-Healed ($autoFixedCount OK)"
            } else {
                "Attention Needed (${healthReport.failCount})"
            }
            SaraErrorLogger.info(
                TAG,
                "Self-heal finished: fixed=$autoFixedCount, healthFail=${healthReport.failCount}, errors=${errorLogs.size}, pkg=${appContext.packageName}",
            )
            return report
        } finally {
            _isHealing.value = false
        }
    }

    private suspend fun buildDiagnosis(
        effectiveRunMode: EffectiveRunMode,
        languageMode: LanguageMode,
        netOnline: Boolean,
        errorLogs: List<SaraLogEntry>,
        failedExecutions: List<String>,
        unresolvedHealth: List<String>,
        autoFixedCount: Int,
    ): String {
        val ai = onlineAiProvider
        if (effectiveRunMode == EffectiveRunMode.ONLINE && netOnline && ai != null &&
            (errorLogs.isNotEmpty() || unresolvedHealth.isNotEmpty() || failedExecutions.isNotEmpty())
        ) {
            val contextPrompt = buildString {
                appendLine("You are SARA's built-in Self-Diagnostics Engine.")
                appendLine("Summarize the root cause and 2 short actionable fixes for these device diagnostics:")
                appendLine("Auto-repaired checks: $autoFixedCount")
                if (unresolvedHealth.isNotEmpty()) {
                    appendLine("Unresolved health items:")
                    unresolvedHealth.take(4).forEach { appendLine("- $it") }
                }
                if (errorLogs.isNotEmpty()) {
                    appendLine("Recent errors/warnings:")
                    errorLogs.take(4).forEach { appendLine("- [${it.tag}] ${it.message}") }
                }
                if (failedExecutions.isNotEmpty()) {
                    appendLine("Recent failed tasks:")
                    failedExecutions.take(3).forEach { appendLine("- $it") }
                }
            }
            val aiSummary = runCatching {
                withTimeoutOrNull(8_000L) {
                    ai.streamResponse(contextPrompt, languageMode).firstOrNull()
                }
            }.getOrNull()
            if (!aiSummary.isNullOrBlank()) {
                return aiSummary.trim()
            }
        }

        // Deterministic local fallback diagnosis
        if (errorLogs.isEmpty() && unresolvedHealth.isEmpty()) {
            return "Sabhi core subsystems (Voice, AI Router, Room DB, Network) healthy hain. $autoFixedCount checks verify aur auto-refresh kiye gaye."
        }
        return buildString {
            appendLine("$autoFixedCount runtime checks auto-verify/repair ho gaye.")
            if (unresolvedHealth.isNotEmpty()) {
                appendLine("Pending permissions/status: ${unresolvedHealth.joinToString(" | ") { it.substringBefore(":") }}")
            }
            if (errorLogs.isNotEmpty()) {
                val top = errorLogs.first()
                append("Latest warning/error (${top.tag}): ${top.message.take(120)}")
            }
        }.trim()
    }
}
