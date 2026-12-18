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
import com.example.vision.CameraVisionManager
import com.example.vision.VisionAiEngine
import com.example.vision.VisionAnalysisEvent
import com.example.vision.VisionFrameBuffer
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
        val requiresCameraPermission: Boolean = false,
        val cameraVisionAction: CameraVisionSubAction? = null,
        val latencyMs: Long = 0L,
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
    private val offlineBrain: OfflineHybridBrain = OfflineHybridBrain(),
    private val memoryLookupProvider: (suspend () -> List<OfflineMemoryItem>)? = null,
    private val offlineSyncQueue: OfflineSyncQueue? = null,
    private val visionFrameBuffer: VisionFrameBuffer? = null,
    private val cameraVisionManager: CameraVisionManager? = null,
    private val visionAiEngine: VisionAiEngine? = null,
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
        val startMs = System.currentTimeMillis()
        val command = rawCommand.trim()
        if (command.isEmpty() && attachmentUri == null) {
            emit(
                RoutedResponseEvent.Completed(
                    agentId = AgentId.PERSONAL_ASSISTANT,
                    runMode = effectiveRunMode,
                    finalText = "Koi command nahi mila. Boliye ya type karein.",
                    isError = true,
                    latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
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

            if (actionResult.cameraVisionSubAction != null) {
                val subAction = actionResult.cameraVisionSubAction
                val camManager = cameraVisionManager
                val frameBuf = visionFrameBuffer
                val visionEngine = visionAiEngine
                val hasCamPermission = camManager?.hasCameraPermission() == true

                if (subAction != CameraVisionSubAction.STOP_CAMERA && !hasCamPermission) {
                    emit(
                        RoutedResponseEvent.Completed(
                            agentId = AgentId.VISION,
                            runMode = EffectiveRunMode.OFFLINE,
                            finalText = "Camera Vision ke liye CAMERA permission allow karein, phir SARA front/back camera se dekh kar batayegi.",
                            requiresCameraPermission = true,
                            cameraVisionAction = subAction,
                        ),
                    )
                    return@flow
                }

                when (subAction) {
                    CameraVisionSubAction.OPEN_LIVE -> {
                        emit(
                            RoutedResponseEvent.Completed(
                                agentId = AgentId.VISION,
                                runMode = effectiveRunMode,
                                finalText = "SARA AI Camera Vision khol rahi hai. Aap front ya back camera se kuch bhi pooch sakte hain.",
                                cameraVisionAction = CameraVisionSubAction.OPEN_LIVE,
                            ),
                        )
                        return@flow
                    }
                    CameraVisionSubAction.OPEN_FRONT -> {
                        frameBuf?.setFrontCamera(true)
                        emit(
                            RoutedResponseEvent.Completed(
                                agentId = AgentId.VISION,
                                runMode = effectiveRunMode,
                                finalText = "Front Camera Vision khol rahi hoon.",
                                cameraVisionAction = CameraVisionSubAction.OPEN_FRONT,
                            ),
                        )
                        return@flow
                    }
                    CameraVisionSubAction.OPEN_BACK -> {
                        frameBuf?.setFrontCamera(false)
                        emit(
                            RoutedResponseEvent.Completed(
                                agentId = AgentId.VISION,
                                runMode = effectiveRunMode,
                                finalText = "Back Camera Vision khol rahi hoon.",
                                cameraVisionAction = CameraVisionSubAction.OPEN_BACK,
                            ),
                        )
                        return@flow
                    }
                    CameraVisionSubAction.START_BACKGROUND -> {
                        emit(
                            RoutedResponseEvent.Completed(
                                agentId = AgentId.VISION,
                                runMode = effectiveRunMode,
                                finalText = "Background AI Camera Vision start kar rahi hoon. Top bar par active privacy notification dikhega.",
                                cameraVisionAction = CameraVisionSubAction.START_BACKGROUND,
                            ),
                        )
                        return@flow
                    }
                    CameraVisionSubAction.SWITCH_LENS -> {
                        val nextIsFront = !(frameBuf?.isFrontCamera?.value ?: false)
                        frameBuf?.setFrontCamera(nextIsFront)
                        emit(
                            RoutedResponseEvent.Completed(
                                agentId = AgentId.VISION,
                                runMode = effectiveRunMode,
                                finalText = if (nextIsFront) "Front camera par switch kar diya gaya hai." else "Back camera par switch kar diya gaya hai.",
                                cameraVisionAction = CameraVisionSubAction.SWITCH_LENS,
                            ),
                        )
                        return@flow
                    }
                    CameraVisionSubAction.STOP_CAMERA -> {
                        camManager?.unbindAll()
                        emit(
                            RoutedResponseEvent.Completed(
                                agentId = AgentId.VISION,
                                runMode = EffectiveRunMode.OFFLINE,
                                finalText = "SARA Camera Vision band kar diya gaya hai.",
                                cameraVisionAction = CameraVisionSubAction.STOP_CAMERA,
                            ),
                        )
                        return@flow
                    }
                    CameraVisionSubAction.ASK_SCENE -> {
                        val lower = effectivePrompt.lowercase()
                        val requestedFront = when {
                            lower.contains("front camera") || lower.contains("selfie") -> true
                            lower.contains("back camera") || lower.contains("rear") -> false
                            else -> frameBuf?.isFrontCamera?.value ?: false
                        }
                        if (camManager != null && visionEngine != null) {
                            camManager.currentLanguageMode = languageMode
                            emit(
                                RoutedResponseEvent.Streaming(
                                    agentId = AgentId.VISION,
                                    runMode = effectiveRunMode,
                                    partialText = "SARA camera se live scene dekh rahi hai...",
                                ),
                            )
                            val frame = if (frameBuf?.hasFreshFrame(2_500L) == true && frameBuf.isFrontCamera.value == requestedFront) {
                                frameBuf.copyLatestFrame()
                            } else {
                                camManager.captureSingleFrame(useFrontCamera = requestedFront, languageMode = languageMode)
                            }
                            var finalVisionText = "Camera frame capture nahi ho paya. Camera permission aur hardware check karein."
                            var visionIsError = frame == null
                            var visionMode = EffectiveRunMode.OFFLINE
                            visionEngine.analyzeCurrentScene(
                                question = effectivePrompt,
                                languageMode = languageMode,
                                isOnline = effectiveRunMode == EffectiveRunMode.ONLINE,
                                providedFrame = frame,
                            ).collect { vEvent ->
                                when (vEvent) {
                                    is VisionAnalysisEvent.Streaming -> {
                                        emit(
                                            RoutedResponseEvent.Streaming(
                                                agentId = AgentId.VISION,
                                                runMode = effectiveRunMode,
                                                partialText = vEvent.partialText,
                                            ),
                                        )
                                    }
                                    is VisionAnalysisEvent.Completed -> {
                                        finalVisionText = vEvent.finalText
                                        visionIsError = vEvent.isError
                                        visionMode = if (vEvent.isOnlineResult) EffectiveRunMode.ONLINE else EffectiveRunMode.OFFLINE
                                    }
                                }
                            }
                            executionHistory.recordExecution(
                                command = classified.rawCommand,
                                intentType = classified.intentType.name,
                                agentId = AgentId.VISION,
                                success = !visionIsError,
                                resultMessage = finalVisionText.take(120),
                            )
                            emit(
                                RoutedResponseEvent.Completed(
                                    agentId = AgentId.VISION,
                                    runMode = visionMode,
                                    finalText = finalVisionText,
                                    isError = visionIsError,
                                    cameraVisionAction = CameraVisionSubAction.ASK_SCENE,
                                ),
                            )
                            return@flow
                        }
                    }
                }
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

        // Fast-path (<5ms): Answer deterministic queries (greetings, time, battery, math, memory recall, help)
        // immediately in BOTH Online and Offline modes without waiting on remote roundtrips.
        if (attachmentUri == null) {
            val memories = runCatching { memoryLookupProvider?.invoke().orEmpty() }.getOrDefault(emptyList())
            val instant = offlineBrain.tryFastInstantReply(
                rawPrompt = effectivePrompt,
                languageMode = languageMode,
                telemetry = telemetry,
                memories = memories,
            )
            if (!instant.isNullOrBlank()) {
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                executionHistory.recordExecution(effectivePrompt, classified.intentType.name, targetAgent, true, instant.take(120))
                emit(
                    RoutedResponseEvent.Completed(
                        agentId = targetAgent,
                        runMode = effectiveRunMode,
                        finalText = instant,
                        isError = false,
                        suggestedWebSearchQuery = searchQueryForBubble,
                        latencyMs = elapsed,
                    ),
                )
                return@flow
            }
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
                        latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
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
                    emit(RoutedResponseEvent.Completed(targetAgent, EffectiveRunMode.OFFLINE, localReply, suggestedWebSearchQuery = searchQueryForBubble, latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)))
                } else {
                    SaraErrorLogger.warn(TAG, "Online AI timed out (${e.localizedMessage}); routing to OfflineHybridBrain.")
                    val memories = runCatching { memoryLookupProvider?.invoke().orEmpty() }.getOrDefault(emptyList())
                    val hybridReply = offlineBrain.generateReply(
                        rawPrompt = effectivePrompt,
                        languageMode = languageMode,
                        telemetry = telemetry,
                        memories = memories,
                        cloudFallbackNote = true,
                    )
                    if (hybridReply.shouldQueueForOnlineSync) {
                        offlineSyncQueue?.enqueue(effectivePrompt, conversationId, languageMode)
                    }
                    executionHistory.recordExecution(effectivePrompt, classified.intentType.name, targetAgent, true, hybridReply.text.take(120))
                    emit(RoutedResponseEvent.Completed(targetAgent, EffectiveRunMode.OFFLINE, hybridReply.text, isError = false, suggestedWebSearchQuery = searchQueryForBubble, latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)))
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
                    emit(RoutedResponseEvent.Completed(targetAgent, EffectiveRunMode.OFFLINE, localReply, suggestedWebSearchQuery = searchQueryForBubble, latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)))
                } else {
                    SaraErrorLogger.error(TAG, "Online AI failed; merging with OfflineHybridBrain", e)
                    val memories = runCatching { memoryLookupProvider?.invoke().orEmpty() }.getOrDefault(emptyList())
                    val hybridReply = offlineBrain.generateReply(
                        rawPrompt = effectivePrompt,
                        languageMode = languageMode,
                        telemetry = telemetry,
                        memories = memories,
                        cloudFallbackNote = true,
                    )
                    if (hybridReply.shouldQueueForOnlineSync) {
                        offlineSyncQueue?.enqueue(effectivePrompt, conversationId, languageMode)
                    }
                    executionHistory.recordExecution(effectivePrompt, classified.intentType.name, targetAgent, true, hybridReply.text.take(120))
                    emit(RoutedResponseEvent.Completed(targetAgent, EffectiveRunMode.OFFLINE, hybridReply.text, isError = false, suggestedWebSearchQuery = searchQueryForBubble, latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)))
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
                        latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                    ),
                )
            } else {
                val memories = runCatching { memoryLookupProvider?.invoke().orEmpty() }.getOrDefault(emptyList())
                val hybridReply = offlineBrain.generateReply(
                    rawPrompt = effectivePrompt,
                    languageMode = languageMode,
                    telemetry = telemetry,
                    memories = memories,
                    cloudFallbackNote = false,
                )
                if (hybridReply.shouldQueueForOnlineSync) {
                    offlineSyncQueue?.enqueue(effectivePrompt, conversationId, languageMode)
                }
                emit(
                    RoutedResponseEvent.Completed(
                        agentId = targetAgent,
                        runMode = EffectiveRunMode.OFFLINE,
                        finalText = hybridReply.text,
                        isError = false,
                        suggestedWebSearchQuery = searchQueryForBubble,
                        latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                    ),
                )
            }
        }
    }
}
