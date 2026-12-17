package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.automation.AutomationTaskState
import com.example.core.automation.StepStatus
import com.example.ui.theme.SaraAmber
import com.example.ui.theme.SaraCrimson
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraOutline
import com.example.ui.theme.SaraSurfaceElevated
import com.example.ui.theme.SaraTextMuted
import com.example.ui.theme.SaraTextSecondary
import com.example.ui.theme.SaraViolet

@Composable
fun LiveTaskPanel(
    taskState: AutomationTaskState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    pendingApprovalPrompt: String? = null,
    onApproveStep: () -> Unit = {},
    onRejectStep: () -> Unit = {},
) {
    val waitingApproval = taskState.steps.any { it.status == StepStatus.WAITING_APPROVAL } ||
        !pendingApprovalPrompt.isNullOrBlank()

    val borderColor = when {
        waitingApproval -> SaraAmber.copy(alpha = 0.85f)
        taskState.errorDetails != null || taskState.isCancelled -> SaraCrimson.copy(alpha = 0.7f)
        taskState.isPaused -> SaraAmber.copy(alpha = 0.7f)
        taskState.isRunning -> SaraCyan.copy(alpha = 0.75f)
        else -> SaraOutline
    }

    SaraGlassCard(
        elevated = true,
        borderColor = borderColor,
        modifier = modifier.testTag("live_task_panel"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (taskState.instruction.isBlank()) {
                        "Live Task Panel • Ready"
                    } else {
                        "Task: ${taskState.instruction}"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = SaraCyan,
                )
                if (taskState.taskId.isNotBlank()) {
                    Text(
                        text = "ID: ${taskState.taskId} • ${taskState.currentAction}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SaraTextSecondary,
                    )
                }
            }
            Surface(
                shape = MaterialTheme.shapes.extraSmall,
                color = SaraSurfaceElevated,
                border = BorderStroke(1.dp, SaraViolet.copy(alpha = 0.5f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Android,
                        contentDescription = "Current app",
                        tint = SaraCyan,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = taskState.currentApp,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.testTag("live_task_current_app"),
                    )
                }
            }
        }

        if (taskState.steps.isEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "No active multi-step task. Run a Skydive command on Core or here to track live step verification.",
                style = MaterialTheme.typography.bodySmall,
                color = SaraTextSecondary,
            )
        } else {
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                taskState.steps.forEach { step ->
                    val stepColor = when (step.status) {
                        StepStatus.COMPLETED -> SaraEmerald
                        StepStatus.RUNNING -> SaraCyan
                        StepStatus.FAILED, StepStatus.CANCELLED -> SaraCrimson
                        StepStatus.WAITING_APPROVAL, StepStatus.PAUSED -> SaraAmber
                        StepStatus.PENDING -> SaraTextMuted
                    }
                    val stepIcon = when (step.status) {
                        StepStatus.COMPLETED -> Icons.Filled.CheckCircle
                        StepStatus.RUNNING -> Icons.Filled.HourglassTop
                        StepStatus.FAILED, StepStatus.CANCELLED -> Icons.Filled.Error
                        StepStatus.WAITING_APPROVAL -> Icons.Filled.Security
                        StepStatus.PAUSED -> Icons.Filled.Pause
                        StepStatus.PENDING -> Icons.Filled.RadioButtonUnchecked
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = stepIcon,
                            contentDescription = step.status.label,
                            tint = stepColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "[${step.status.symbol}] ${step.label}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (step.status == StepStatus.PENDING) SaraTextSecondary else Color.White,
                            modifier = Modifier.weight(1f),
                        )
                        if (!step.targetApp.isNullOrBlank()) {
                            Text(
                                text = step.targetApp,
                                style = MaterialTheme.typography.labelSmall,
                                color = SaraTextMuted,
                            )
                        }
                    }
                }
            }
        }

        if (waitingApproval) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = MaterialTheme.shapes.small,
                color = SaraAmber.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, SaraAmber.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        text = pendingApprovalPrompt ?: "Confirmation required before continuing this sensitive action.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onApproveStep,
                            colors = ButtonDefaults.buttonColors(containerColor = SaraEmerald),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("task_approve_btn"),
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = Color.Black)
                            Spacer(modifier = Modifier.padding(2.dp))
                            Text("Approve", color = Color.Black)
                        }
                        OutlinedButton(
                            onClick = onRejectStep,
                            border = BorderStroke(1.dp, SaraCrimson),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = SaraCrimson),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("task_reject_btn"),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null)
                            Spacer(modifier = Modifier.padding(2.dp))
                            Text("Cancel")
                        }
                    }
                }
            }
        }

        if (!taskState.verificationResult.isBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Verification: ${taskState.verificationResult}",
                style = MaterialTheme.typography.labelMedium,
                color = SaraEmerald,
            )
        }

        if (!taskState.errorDetails.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Error: ${taskState.errorDetails}",
                style = MaterialTheme.typography.bodySmall,
                color = SaraCrimson,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (taskState.isPaused) {
                Button(
                    onClick = onResume,
                    colors = ButtonDefaults.buttonColors(containerColor = SaraEmerald),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("task_resume_btn"),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.Black)
                    Spacer(modifier = Modifier.padding(2.dp))
                    Text("Resume", color = Color.Black)
                }
            } else {
                OutlinedButton(
                    onClick = onPause,
                    enabled = taskState.isRunning && !waitingApproval,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("task_pause_btn"),
                ) {
                    Icon(Icons.Filled.Pause, contentDescription = null)
                    Spacer(modifier = Modifier.padding(2.dp))
                    Text("Pause")
                }
            }

            Button(
                onClick = onStop,
                colors = ButtonDefaults.buttonColors(containerColor = SaraCrimson),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("task_stop_btn"),
            ) {
                Icon(Icons.Filled.Stop, contentDescription = null, tint = Color.White)
                Spacer(modifier = Modifier.padding(2.dp))
                Text("Stop", color = Color.White)
            }
        }
    }
}
