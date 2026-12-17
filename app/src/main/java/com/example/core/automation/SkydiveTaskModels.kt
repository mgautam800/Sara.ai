package com.example.core.automation

enum class StepStatus(val symbol: String, val label: String) {
    PENDING("○", "Pending"),
    RUNNING("→", "Running"),
    COMPLETED("✓", "Completed"),
    FAILED("!", "Failed"),
    WAITING_APPROVAL("?", "Approval Required"),
    PAUSED("‖", "Paused"),
    CANCELLED("×", "Cancelled"),
}

data class TaskStep(
    val index: Int,
    val label: String,
    val targetApp: String? = null,
    val status: StepStatus = StepStatus.PENDING,
    val detail: String? = null,
)

data class AutomationTaskState(
    val taskId: String = "",
    val instruction: String = "",
    val currentApp: String = "SARA Ultimate",
    val currentAction: String = "Standby",
    val steps: List<TaskStep> = emptyList(),
    val verificationResult: String = "",
    val errorDetails: String? = null,
    val isPaused: Boolean = false,
    val isCancelled: Boolean = false,
    val isRunning: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val completedStepCount: Int
        get() = steps.count { it.status == StepStatus.COMPLETED }
}

data class SecurityApprovalPreferences(
    val confirmBeforeMessages: Boolean = true,
    val confirmBeforeSocialActions: Boolean = true,
    val confirmBeforePurchases: Boolean = true,
    val allowCloudScreenUpload: Boolean = false,
)

data class PermissionStatusItem(
    val id: String,
    val title: String,
    val granted: Boolean,
    val statusLabel: String,
    val rationale: String,
    val phaseNote: String? = null,
)
