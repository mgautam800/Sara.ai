package com.example.capture

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface ScreenshotWorkflowState {
    data object Idle : ScreenshotWorkflowState
    data class AwaitingConsent(val triggerCommand: String) : ScreenshotWorkflowState
    data object Capturing : ScreenshotWorkflowState
    data class Captured(val screenshot: CapturedScreenshot) : ScreenshotWorkflowState
    data class Failed(val message: String) : ScreenshotWorkflowState
}

class ScreenCaptureManager(
    val projectionManager: SaraMediaProjectionManager,
    val repository: ScreenshotRepository,
) {
    private val _workflowState = MutableStateFlow<ScreenshotWorkflowState>(ScreenshotWorkflowState.Idle)
    val workflowState: StateFlow<ScreenshotWorkflowState> = _workflowState.asStateFlow()

    fun isScreenshotCommand(rawText: String): Boolean {
        val lower = rawText.lowercase().trim()
        val exactOrContains = listOf(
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
        )
        return exactOrContains.any { lower.contains(it) }
    }

    fun requestUserConsentForScreenshot(triggerCommand: String) {
        _workflowState.value = ScreenshotWorkflowState.AwaitingConsent(triggerCommand)
    }

    fun createScreenCaptureConsentIntent(): Intent = projectionManager.createConsentIntent()

    suspend fun handleConsentResultAndCapture(resultCode: Int, data: Intent?): CaptureOutcome {
        _workflowState.value = ScreenshotWorkflowState.Capturing
        val outcome = projectionManager.captureSingleFrame(resultCode, data)
        _workflowState.value = when (outcome) {
            is CaptureOutcome.Success -> ScreenshotWorkflowState.Captured(outcome.screenshot)
            is CaptureOutcome.Failure -> ScreenshotWorkflowState.Failed(outcome.reason)
        }
        return outcome
    }

    fun resetWorkflowState() {
        _workflowState.value = ScreenshotWorkflowState.Idle
    }
}
