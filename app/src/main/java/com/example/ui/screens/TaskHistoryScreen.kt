package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ExecutionHistoryEntity
import com.example.ui.components.SaraGlassCard
import com.example.ui.theme.SaraCrimson
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraOutline
import com.example.ui.theme.SaraTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class TaskHistoryFilter(val label: String) {
    ALL("All"),
    SUCCESS("Success"),
    FAILED("Failed"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskHistoryScreen(
    persistedHistory: List<ExecutionHistoryEntity>,
    onReplayCommand: (String) -> Unit,
    onClearHistory: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var filter by remember { mutableStateOf(TaskHistoryFilter.ALL) }
    val timeFormatter = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    val filteredItems = remember(persistedHistory, filter) {
        when (filter) {
            TaskHistoryFilter.ALL -> persistedHistory
            TaskHistoryFilter.SUCCESS -> persistedHistory.filter { it.status == "SUCCESS" }
            TaskHistoryFilter.FAILED -> persistedHistory.filter { it.status != "SUCCESS" }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("task_history_back"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back_button),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Task History & Audit Log",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = "${persistedHistory.size} Room-persisted actions",
                        style = MaterialTheme.typography.labelMedium,
                        color = SaraCyan,
                    )
                }
                if (persistedHistory.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onClearHistory,
                        border = BorderStroke(1.dp, SaraCrimson.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = SaraCrimson),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("clear_task_history_btn"),
                    ) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null)
                        Spacer(modifier = Modifier.padding(2.dp))
                        Text("Clear")
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TaskHistoryFilter.entries.forEach { option ->
                    FilterChip(
                        selected = filter == option,
                        onClick = { filter = option },
                        label = { Text(option.label) },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                }
            }

            if (filteredItems.isEmpty()) {
                SaraGlassCard(borderColor = SaraOutline) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null, tint = SaraCyan)
                        Text(
                            text = "No task execution logs yet",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Every verified command and automation result is recorded here with its agent and timestamp.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SaraTextSecondary,
                        )
                    }
                }
            } else {
                filteredItems.forEach { entry ->
                    val isSuccess = entry.status == "SUCCESS"
                    val accent = if (isSuccess) SaraEmerald else SaraCrimson
                    SaraGlassCard(borderColor = accent.copy(alpha = 0.45f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = if (isSuccess) Icons.Filled.CheckCircle else Icons.Filled.Error,
                                    contentDescription = entry.status,
                                    tint = accent,
                                )
                                Text(
                                    text = "${entry.intentType} • ${entry.agentId}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accent,
                                )
                            }
                            Text(
                                text = timeFormatter.format(Date(entry.timestamp)),
                                style = MaterialTheme.typography.labelSmall,
                                color = SaraTextSecondary,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = entry.command,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = entry.resultMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = SaraTextSecondary,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { onReplayCommand(entry.command) },
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(Icons.Filled.Replay, contentDescription = null)
                            Spacer(modifier = Modifier.padding(3.dp))
                            Text("Re-run Command")
                        }
                    }
                }
            }
        }
    }
}
