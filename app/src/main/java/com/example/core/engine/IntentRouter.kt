package com.example.core.engine

import com.example.capture.ScreenCaptureManager
import com.example.core.ai.ConversationalAiStreamer
import com.example.core.device.NetworkStatus
import com.example.core.model.AgentId
import com.example.core.model.EffectiveRunMode
import com.example.core.model.LanguageMode
import com.example.core.model.SystemTelemetry
import com.example.diagnostics.SaraDiagnostics
import com.example.diagnostics.SaraErrorLogger
import com.example.diagnostics.SaraSelfHealingEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

private const val TAG = "IntentRouter"

sealed interface RoutedResponseEvent {
    data class Streaming(
        val agentId: AgentId,
        val runMode: EffectiveRunMode,
        val partialText: String,
    ) : RoutedResponseEvent

    data class Completed(
        val agentId: AgentId,
        val runMode: EffectiveRunMode,
        val finalText: String,
        val isError: Boolean = false,
        val requiresScreenshotConsent: Boolean = false,
        val memoryApprovalDraft: String? = null,
        val suggestedWebSearchQuery: String? = null,
    ) : RoutedResponseEvent
}

class IntentRouter(
    private val classifier: CommandClassifier,
    private val taskExecutor: TaskExecutor,
    private val screenCaptureManager: ScreenCaptureManager,
    private val aiStreamer: ConversationalAiStreamer,
    private val executionHistory: ExecutionHistory,
    private val diagnostics: SaraDiagnostics,
    private val selfHealingEngine: SaraSelfHealingEngine? = null,
) {
    fun routeAndExecute(
        rawCommand: String,
        conversationId: Long?,
        effectiveRunMode: EffectiveRunMode,
        languageMode: LanguageMode,
        telemetry: SystemTelemetry,
        networkStatus: NetworkStatus,
        attachmentUri: String? = null,
        excludeMessageId: Long? = null,
    ): Flow<RoutedResponseEvent> = flow {
        val command = rawCommand.trim()
        if (command.isEmpty() && attachmentUri == null) {
            emit(
                RoutedResponseEvent.Completed(
                    agentId = AgentId.PERSONAL_ASSISTANT,
                    runMode = effectiveRunMode,
                    finalText = "Koi command nahi mila. Boliye ya type karein.",
                    isError = true,
                ),
            )
            return@flow
        }

        val effectivePrompt = command.ifBlank { "Is attached image ko analyze karke helpful summary dein." }
        val classified = classifier.classify(effectivePrompt)
        SaraErrorLogger.info(TAG, "Classified '${classified.rawCommand.take(40)}' -> ${classified.intentType} (${classified.suggestedAgent})")

        if (attachmentUri == null) {
            val actionResult = taskExecutor.executeAllowlistedTask(
                classified = classified,
                telemetry = telemetry,
                networkStatus = networkStatus,
            )

            if (actionResult.requiresScreenshotConsent) {
                screenCaptureManager.requestUserConsentForScreenshot(classified.rawCommand)
                emit(
                    RoutedResponseEvent.Completed(
                        agentId = AgentId.VISION,
                        runMode = EffectiveRunMode.OFFLINE,
                        finalText = actionResult.message,
                        requiresScreenshotConsent = true,
                    ),
                )
                return@flow
            }

            if (actionResult.runSelfHealAndRepair) {
                val healer = selfHealingEngine
                if (healer != null) {
                    emit(
                        RoutedResponseEvent.Streaming(
                            agentId = AgentId.SECURITY,
                            runMode = effectiveRunMode,
                            partialText = "SARA apne runtime aur sensors ko scan karke auto-repair kar rahi hai...",
                        ),
                    )
                    val healReport = healer.runAutoHealAndDiagnose(effectiveRunMode, languageMode)
                    executionHistory.recordExecution(
                        command = classified.rawCommand,
                        intentType = classified.intentType.name,
                        agentId = AgentId.SECURITY,
                        success = healReport.healthReport.failCount == 0,
                        resultMessage = "AutoFixed=${healReport.autoFixedCount}, FAIL=${healReport.healthReport.failCount}",
                    )
                    emit(
                        RoutedResponseEvent.Completed(
                            agentId = AgentId.SECURITY,
                            runMode = effectiveRunMode,
                            finalText = healReport.formattedSummary(),
                        ),
                    )
                } else {
                    val report = diagnostics.runHealthCheck()
                    emit(
                        RoutedResponseEvent.Completed(
                            agentId = AgentId.SECURITY,
                            runMode = EffectiveRunMode.OFFLINE,
                            finalText = report.formattedSummary(),
                        ),
                    )
                }
                return@flow
            }

            if (actionResult.runDiagnosticsCheck) {
                val report = diagnostics.runHealthCheck()
                executionHistory.recordExecution(
                    command = classified.rawCommand,
                    intentType = classified.intentType.name,
                    agentId = AgentId.SECURITY,
                    success = report.failCount == 0,
                    resultMessage = "PASS=${report.passCount}, FAIL=${report.failCount}",
                )
                emit(
                    RoutedResponseEvent.Completed(
                        agentId = AgentId.SECURITY,
                        runMode = EffectiveRunMode.OFFLINE,
                        finalText = report.formattedSummary(),
                    ),
                )
                return@flow
            }

            if (actionResult.handled) {
                emit(
                    RoutedResponseEvent.Completed(
                        agentId = actionResult.agentId,
                        runMode = EffectiveRunMode.OFFLINE,
                        finalText = actionResult.message,
                        isError = actionResult.isError,
                        memoryApprovalDraft = actionResult.requiresMemoryApprovalDraft,
                    ),
                )
                return@flow
            }
        }

        val targetAgent = if (attachmentUri != null) AgentId.VISION else classified.suggestedAgent
        val searchQueryForBubble = if (classified.intentType == CommandIntentType.GOOGLE_RESEARCH) {
            classified.webSearchQuery
        } else {
            null
        }

        if (effectiveRunMode == EffectiveRunMode.ONLINE) {
            emit(
                RoutedResponseEvent.Streaming(
                    agentId = targetAgent,
                    runMode = EffectiveRunMode.ONLINE,
                    partialText = "SARA soch rahi hai...",
                ),
            )
            try {
                var latest = ""
                aiStreamer.streamConversationTurn(
                    userPrompt = effectivePrompt,
                    conversationId = conversationId,
                    languageMode = languageMode,
                    attachmentUri = attachmentUri,
                    excludeMessageId = excludeMessageId,
                ).collect { accumulated ->
                    latest = accumulated
                    emit(
                        RoutedResponseEvent.Streaming(
                            agentId = targetAgent,
                            runMode = EffectiveRunMode.ONLINE,
                            partialText = accumulated,
                        ),
                    )
                }
                executionHistory.recordExecution(
                    command = effectivePrompt,
                    intentType = classified.intentType.name,
                    agentId = targetAgent,
                    success = true,
                    resultMessage = latest.take(120),
                )
                emit(
                    RoutedResponseEvent.Completed(
                        agentId = targetAgent,
                        runMode = EffectiveRunMode.ONLINE,
                        finalText = latest,
                        suggestedWebSearchQuery = searchQueryForBubble,
                    ),
                )
            } catch (e: TimeoutCancellationException) {
                val localFlow = aiStreamer.streamLocalServerTurn(effectivePrompt, conversationId, languageMode, excludeMessageId)
                var localReply = ""
                if (localFlow != null) {
                    runCatching {
                        localFlow.collect { chunk ->
                            localReply = chunk
                            emit(RoutedResponseEvent.Streaming(targetAgent, EffectiveRunMode.OFFLINE, chunk))
                        }
                    }
                }
                if (localReply.isNotBlank()) {
                    executionHistory.recordExecution(effectivePrompt, classified.intentType.name, targetAgent, true, localReply.take(120))
                    emit(RoutedResponseEvent.Completed(targetAgent, EffectiveRunMode.OFFLINE, localReply, suggestedWebSearchQuery = searchQueryForBubble))
                } else {
                    val msg = "Online AI timed out. Internet connection check karke dobara try karein."
                    SaraErrorLogger.warn(TAG, "$msg (${e.localizedMessage})")
                    executionHistory.recordExecution(effectivePrompt, classified.intentType.name, targetAgent, false, msg)
                    emit(RoutedResponseEvent.Completed(targetAgent, EffectiveRunMode.ONLINE, msg, isError = true, suggestedWebSearchQuery = searchQueryForBubble))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val localFlow = aiStreamer.streamLocalServerTurn(effectivePrompt, conversationId, languageMode, excludeMessageId)
                var localReply = ""
                if (localFlow != null) {
                    runCatching {
                        localFlow.collect { chunk ->
                            localReply = chunk
                            emit(RoutedResponseEvent.Streaming(targetAgent, EffectiveRunMode.OFFLINE, chunk))
                        }
                    }
                }
                if (localReply.isNotBlank()) {
                    executionHistory.recordExecution(effectivePrompt, classified.intentType.name, targetAgent, true, localReply.take(120))
                    emit(RoutedResponseEvent.Completed(targetAgent, EffectiveRunMode.OFFLINE, localReply, suggestedWebSearchQuery = searchQueryForBubble))
                } else {
                    val msg = "Online AI error: ${e.localizedMessage ?: "Unable to connect to Gemini AI."}"
                    SaraErrorLogger.error(TAG, msg, e)
                    executionHistory.recordExecution(effectivePrompt, classified.intentType.name, targetAgent, false, msg)
                    emit(RoutedResponseEvent.Completed(targetAgent, EffectiveRunMode.ONLINE, msg, isError = true, suggestedWebSearchQuery = searchQueryForBubble))
                }
            }
        } else {
            val localFlow = if (attachmentUri == null) {
                aiStreamer.streamLocalServerTurn(effectivePrompt, conversationId, languageMode, excludeMessageId)
            } else {
                null
            }
            var localReply = ""
            if (localFlow != null) {
                runCatching {
                    localFlow.collect { chunk ->
                        localReply = chunk
                        emit(RoutedResponseEvent.Streaming(targetAgent, EffectiveRunMode.OFFLINE, chunk))
                    }
                }
            }
            if (localReply.isNotBlank()) {
                executionHistory.recordExecution(effectivePrompt, classified.intentType.name, targetAgent, true, localReply.take(120))
                emit(
                    RoutedResponseEvent.Completed(
                        agentId = targetAgent,
                        runMode = EffectiveRunMode.OFFLINE,
                        finalText = localReply,
                        isError = false,
                        suggestedWebSearchQuery = searchQueryForBubble,
                    ),
                )
            } else {
                val offlineReply = when (languageMode) {
                    LanguageMode.HINDI ->
                        "अभी ऑफ़लाइन मोड सक्रिय है। ऑफ़लाइन में आप ऐप खोल सकते हैं, अनइंस्टॉल/सेटिंग्स डायलॉग खोल सकते हैं, स्क्रीनशॉट ले सकते हैं, और मेमोरी देख सकते हैं। AI कोडिंग, रिसर्च और बातचीत के लिए इंटरनेट ऑन करें या Local AI Server (127.0.0.1:8080) कनेक्ट करें।"
                    LanguageMode.ENGLISH ->
                        "Offline mode is active. Offline you can launch/uninstall apps, open all Android Settings, take screenshots, query Memory, and run Diagnostics. Connect to internet or a local llama.cpp server (127.0.0.1:8080) for full AI chat."
                    else ->
                        "Abhi Offline mode active hai. Offline mein aap apps khol/uninstall kar sakte hain, all Settings open kar sakte hain, screenshot le sakte hain, aur Memory check kar sakte hain. Full AI ke liye internet on karein ya Local Server (127.0.0.1:8080) connect karein."
                }
                emit(
                    RoutedResponseEvent.Completed(
                        agentId = targetAgent,
                        runMode = EffectiveRunMode.OFFLINE,
                        finalText = offlineReply,
                        isError = false,
                        suggestedWebSearchQuery = searchQueryForBubble,
                    ),
                )
            }
        }
    }
}
