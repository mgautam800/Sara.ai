package com.example.core.engine

import com.example.core.device.NetworkStatus
import com.example.core.model.AgentId
import com.example.core.model.SystemTelemetry
import com.example.diagnostics.SaraErrorLogger

private const val TAG = "TaskExecutor"

data class ExecutedActionResult(
    val handled: Boolean,
    val agentId: AgentId,
    val message: String,
    val isError: Boolean = false,
    val requiresScreenshotConsent: Boolean = false,
    val requiresMemoryApprovalDraft: String? = null,
    val runDiagnosticsCheck: Boolean = false,
    val runSelfHealAndRepair: Boolean = false,
    val cameraVisionSubAction: CameraVisionSubAction? = null,
)

class TaskExecutor(
    private val actionRegistry: ActionRegistry,
    private val executionHistory: ExecutionHistory,
) {
    suspend fun executeAllowlistedTask(
        classified: ClassifiedCommand,
        telemetry: SystemTelemetry,
        networkStatus: NetworkStatus,
    ): ExecutedActionResult {
        return when (classified.intentType) {
            CommandIntentType.SCREENSHOT -> {
                SaraErrorLogger.info(TAG, "Routed to Android MediaProjection screenshot workflow.")
                ExecutedActionResult(
                    handled = true,
                    agentId = AgentId.VISION,
                    message = "Screen capture permission request opening... Allow Android screen capture to save to Pictures/SARA.",
                    requiresScreenshotConsent = true,
                )
            }

            CommandIntentType.CAMERA_VISION -> {
                SaraErrorLogger.info(TAG, "Routed to SARA AI Camera Vision (${classified.cameraVisionSubAction}).")
                ExecutedActionResult(
                    handled = true,
                    agentId = AgentId.VISION,
                    message = classified.rawCommand,
                    cameraVisionSubAction = classified.cameraVisionSubAction ?: CameraVisionSubAction.ASK_SCENE,
                )
            }

            CommandIntentType.SELF_HEAL,
            CommandIntentType.SELF_UPDATE,
            -> {
                ExecutedActionResult(
                    handled = true,
                    agentId = AgentId.SECURITY,
                    message = "SARA autonomous self-update aur self-healing scan chala rahi hai...",
                    runSelfHealAndRepair = true,
                )
            }

            CommandIntentType.AUTONOMOUS_FEATURE_SYNTHESIS -> {
                val synthesisMsg = actionRegistry.synthesizeAndRegisterDynamicFeature(classified.rawCommand)
                executionHistory.recordExecution(
                    command = classified.rawCommand,
                    intentType = classified.intentType.name,
                    agentId = AgentId.DEVELOPER,
                    success = true,
                    resultMessage = synthesisMsg,
                )
                ExecutedActionResult(
                    handled = true,
                    agentId = AgentId.DEVELOPER,
                    message = synthesisMsg,
                )
            }

            CommandIntentType.DIAGNOSTICS -> {
                ExecutedActionResult(
                    handled = true,
                    agentId = AgentId.SECURITY,
                    message = "Running SARA System Health Check...",
                    runDiagnosticsCheck = true,
                )
            }

            CommandIntentType.MEMORY_SAVE -> {
                val draft = classified.memorySaveDraft.orEmpty().ifBlank { classified.rawCommand }
                val (agent, prompt) = actionRegistry.getMemorySaveApprovalPrompt(draft)
                ExecutedActionResult(
                    handled = true,
                    agentId = agent,
                    message = prompt,
                    requiresMemoryApprovalDraft = draft,
                )
            }

            CommandIntentType.MEMORY_QUERY -> {
                val resultText = actionRegistry.queryApprovedMemories(classified.rawCommand)
                executionHistory.recordExecution(
                    command = classified.rawCommand,
                    intentType = classified.intentType.name,
                    agentId = AgentId.PERSONAL_ASSISTANT,
                    success = true,
                    resultMessage = resultText,
                )
                ExecutedActionResult(
                    handled = true,
                    agentId = AgentId.PERSONAL_ASSISTANT,
                    message = resultText,
                )
            }

            CommandIntentType.PHONE_CONTROL,
            CommandIntentType.WEB_QUERY,
            -> {
                val localResult = actionRegistry.runDeviceTool(
                    rawCommand = classified.rawCommand,
                    telemetry = telemetry,
                    networkStatus = networkStatus,
                )
                if (localResult.handled) {
                    executionHistory.recordExecution(
                        command = classified.rawCommand,
                        intentType = classified.intentType.name,
                        agentId = localResult.agentId,
                        success = !localResult.isError,
                        resultMessage = localResult.message,
                    )
                    ExecutedActionResult(
                        handled = true,
                        agentId = localResult.agentId,
                        message = localResult.message,
                        isError = localResult.isError,
                    )
                } else {
                    ExecutedActionResult(
                        handled = false,
                        agentId = classified.suggestedAgent,
                        message = "",
                    )
                }
            }

            CommandIntentType.GOOGLE_RESEARCH,
            CommandIntentType.CODING,
            CommandIntentType.FORM_FILL,
            CommandIntentType.BUSINESS_TASK,
            CommandIntentType.CONVERSATION,
            -> {
                val localResult = actionRegistry.runDeviceTool(
                    rawCommand = classified.rawCommand,
                    telemetry = telemetry,
                    networkStatus = networkStatus,
                )
                if (localResult.handled) {
                    executionHistory.recordExecution(
                        command = classified.rawCommand,
                        intentType = CommandIntentType.PHONE_CONTROL.name,
                        agentId = localResult.agentId,
                        success = !localResult.isError,
                        resultMessage = localResult.message,
                    )
                    ExecutedActionResult(
                        handled = true,
                        agentId = localResult.agentId,
                        message = localResult.message,
                        isError = localResult.isError,
                    )
                } else {
                    ExecutedActionResult(
                        handled = false,
                        agentId = classified.suggestedAgent,
                        message = "",
                    )
                }
            }
        }
    }
}
