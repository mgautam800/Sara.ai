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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.diagnostics.CheckStatus
import com.example.diagnostics.HealthCheckReport
import com.example.diagnostics.SaraLogEntry
import com.example.diagnostics.SelfHealingReport
import com.example.services.ServiceHealthSnapshot
import com.example.ui.components.SaraGlassCard
import com.example.ui.theme.SaraAmber
import com.example.ui.theme.SaraBlack
import com.example.ui.theme.SaraCrimson
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraOutline
import com.example.ui.theme.SaraSurfaceElevated
import com.example.ui.theme.SaraTextMuted
import com.example.ui.theme.SaraTextSecondary
import com.example.ui.theme.SaraViolet

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticsScreen(
    report: HealthCheckReport?,
    serviceHealth: ServiceHealthSnapshot,
    logs: List<SaraLogEntry>,
    onRunHealthCheck: () -> Unit,
    onOpenBatteryOptimization: () -> Unit,
    onOpenScreenshotTools: () -> Unit,
    onClearLogs: () -> Unit,
    onBack: () -> Unit,
    selfHealingReport: SelfHealingReport? = null,
    isSelfHealing: Boolean = false,
    onRunSelfHeal: () -> Unit = {},
) {
    BackHandler(onBack = onBack)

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
                        .testTag("diagnostics_back"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back_button),
                    )
                }
                Column {
                    Text(
                        text = "SARA Reliability & Diagnostics",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = "Service: ${serviceHealth.serviceState.label} • Live System Audit",
                        style = MaterialTheme.typography.labelMedium,
                        color = SaraCyan,
                    )
                }
            }

            Button(
                onClick = onRunSelfHeal,
                enabled = !isSelfHealing,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SaraCyan,
                    contentColor = SaraBlack,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("self_heal_button"),
            ) {
                if (isSelfHealing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = SaraBlack,
                    )
                } else {
                    Icon(Icons.Filled.AutoFixHigh, contentDescription = null, tint = SaraBlack)
                }
                Spacer(modifier = Modifier.padding(4.dp))
                Text(
                    text = if (isSelfHealing) "SELF-HEALING RUNTIME..." else "AI SELF-HEAL & AUTO-REPAIR",
                    color = SaraBlack,
                )
            }

            Button(
                onClick = onRunHealthCheck,
                colors = ButtonDefaults.buttonColors(containerColor = SaraViolet),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("run_health_check_button"),
            ) {
                Icon(Icons.Filled.HealthAndSafety, contentDescription = null, tint = Color.White)
                Spacer(modifier = Modifier.padding(4.dp))
                Text("RUN SARA HEALTH CHECK", color = Color.White)
            }

            if (selfHealingReport != null) {
                SaraGlassCard(
                    elevated = true,
                    borderColor = SaraCyan.copy(alpha = 0.65f),
                    modifier = Modifier.testTag("self_healing_report_card"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Self-Healing Audit",
                            style = MaterialTheme.typography.titleMedium,
                            color = SaraCyan,
                        )
                        Text(
                            text = "${selfHealingReport.autoFixedCount} Auto-Fixed • ${selfHealingReport.recentErrorCount} Errors",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selfHealingReport.healthReport.failCount == 0) SaraEmerald else SaraAmber,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = selfHealingReport.aiRootCauseDiagnosis,
                        style = MaterialTheme.typography.bodySmall,
                        color = SaraTextSecondary,
                    )
                    if (selfHealingReport.actions.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        selfHealingReport.actions.forEach { act ->
                            Text(
                                text = "${if (act.resolved) "✓" else "!"} ${act.component}: ${act.fixApplied}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (act.resolved) SaraEmerald else SaraAmber,
                            )
                        }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenBatteryOptimization,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("diag_battery_guide_btn"),
                ) {
                    Icon(Icons.Filled.BatteryChargingFull, contentDescription = null)
                    Spacer(modifier = Modifier.padding(3.dp))
                    Text("Battery Guide")
                }
                OutlinedButton(
                    onClick = onOpenScreenshotTools,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("diag_screenshot_btn"),
                ) {
                    Icon(Icons.Filled.Screenshot, contentDescription = null)
                    Spacer(modifier = Modifier.padding(3.dp))
                    Text("Screenshot Setup")
                }
            }

            if (report != null) {
                SaraGlassCard(elevated = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Health Report Summary",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "PASS ${report.passCount} • FAIL ${report.failCount} • N/A ${report.notAvailableCount}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (report.failCount == 0) SaraEmerald else SaraAmber,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        report.items.forEach { item ->
                            val statusColor = when (item.status) {
                                CheckStatus.PASS -> SaraEmerald
                                CheckStatus.FAIL -> SaraCrimson
                                CheckStatus.NOT_AVAILABLE -> SaraAmber
                            }
                            val statusIcon = when (item.status) {
                                CheckStatus.PASS -> Icons.Filled.CheckCircle
                                CheckStatus.FAIL -> Icons.Filled.Error
                                CheckStatus.NOT_AVAILABLE -> Icons.AutoMirrored.Filled.HelpOutline
                            }
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = SaraSurfaceElevated,
                                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = statusIcon,
                                        contentDescription = item.status.label,
                                        tint = statusColor,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = item.name,
                                                style = MaterialTheme.typography.titleSmall,
                                            )
                                            Text(
                                                text = item.status.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = statusColor,
                                            )
                                        }
                                        Text(
                                            text = item.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SaraTextSecondary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                SaraGlassCard {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = SaraCyan)
                        Text(
                            text = "Tap 'RUN SARA HEALTH CHECK' above to inspect background service, microphone, battery optimization, MediaProjection, AI, and database state.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SaraTextSecondary,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Runtime Logs (${logs.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = SaraTextSecondary,
                )
                if (logs.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onClearLogs,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Text("Clear Logs")
                    }
                }
            }

            if (logs.isEmpty()) {
                SaraGlassCard(borderColor = SaraOutline) {
                    Text(
                        text = "No runtime warnings or errors captured in this session.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SaraTextMuted,
                    )
                }
            } else {
                logs.take(20).forEach { entry ->
                    val logColor = when (entry.level) {
                        "ERROR" -> SaraCrimson
                        "WARN" -> SaraAmber
                        else -> SaraCyan
                    }
                    SaraGlassCard(borderColor = logColor.copy(alpha = 0.4f)) {
                        Text(
                            text = "[${entry.formattedTime()}] ${entry.level} • ${entry.tag}",
                            style = MaterialTheme.typography.labelSmall,
                            color = logColor,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = entry.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = SaraTextSecondary,
                        )
                    }
                }
            }
        }
    }
}
