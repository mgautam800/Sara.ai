package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.SaraGlassCard
import com.example.ui.theme.SaraAmber
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraTextSecondary
import com.example.ui.theme.SaraViolet

@Composable
fun BatteryOptimizationScreen(
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var isIgnoringBatteryOpt by remember {
        mutableStateOf(checkIgnoringBatteryOptimizations(context))
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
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
                        .testTag("battery_opt_back"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back_button),
                    )
                }
                Column {
                    Text(
                        text = "Nothing Phone & Android 15 Battery Guide",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = "Nothing Phone 1 • Android 15 Optimization",
                        style = MaterialTheme.typography.labelMedium,
                        color = SaraCyan,
                    )
                }
            }

            SaraGlassCard(
                elevated = true,
                borderColor = if (isIgnoringBatteryOpt) SaraEmerald else SaraAmber,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (isIgnoringBatteryOpt) {
                            Icons.Filled.BatteryChargingFull
                        } else {
                            Icons.Filled.BatteryAlert
                        },
                        contentDescription = null,
                        tint = if (isIgnoringBatteryOpt) SaraEmerald else SaraAmber,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isIgnoringBatteryOpt) {
                                "Battery Optimization: Unrestricted / Exempted"
                            } else {
                                "Battery Optimization: Restricted by Android"
                            },
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Tap App Settings below -> App battery usage -> Unrestricted (if available on your build).",
                            style = MaterialTheme.typography.bodySmall,
                            color = SaraTextSecondary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { isIgnoringBatteryOpt = checkIgnoringBatteryOptimizations(context) },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text("Refresh Status")
                }
            }

            OptimizationActionCard(
                icon = Icons.Filled.Settings,
                title = "1. App Battery Usage & Unrestricted Mode",
                description = "Open SARA App Info -> App battery usage -> Enable 'Allow background usage' and choose 'Unrestricted'.",
                buttonLabel = "Open SARA App Info",
                onClick = {
                    openSettingsSafe(
                        context,
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        },
                    )
                },
            )

            OptimizationActionCard(
                icon = Icons.Filled.PowerSettingsNew,
                title = "2. Battery Optimization & Saver Exceptions",
                description = "Review Android's battery optimization list and Battery Saver behavior so active voice foreground services are less likely to be throttled.",
                buttonLabel = "Open Battery Optimization List",
                onClick = {
                    val primary = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    if (!openSettingsSafe(context, primary)) {
                        openSettingsSafe(context, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
                    }
                },
            )

            OptimizationActionCard(
                icon = Icons.Filled.DataUsage,
                title = "3. Background Data & Unrestricted Data",
                description = "Allow background mobile data so Online AI auto-switching stays responsive when Wi-Fi is off.",
                buttonLabel = "Open Background Data Settings",
                onClick = {
                    val dataIntent = Intent(Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    if (!openSettingsSafe(context, dataIntent)) {
                        openSettingsSafe(
                            context,
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:${context.packageName}")
                            },
                        )
                    }
                },
            )

            OptimizationActionCard(
                icon = Icons.Filled.NotificationsActive,
                title = "4. Persistent Notification Permission",
                description = "Android 15 requires visible notifications for active microphone and screen-capture foreground services.",
                buttonLabel = "Open Notification Settings",
                onClick = {
                    val notifIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    }
                    openSettingsSafe(context, notifIntent)
                },
            )

            SaraGlassCard(borderColor = SaraViolet.copy(alpha = 0.5f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = SaraCyan,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Honest Android 15 & Nothing OS Boundaries",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "• These settings improve reliability, but never guarantee permanent background survival under extreme RAM pressure.\n" +
                                "• Swiping SARA from Recents vs Force Stop: Android Force Stop permanently stops all services and boot receivers until you manually open SARA again.\n" +
                                "• Autostart / Sleep Standby Optimization (if present under Nothing OS Battery settings) can be checked in system Battery settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SaraTextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OptimizationActionCard(
    icon: ImageVector,
    title: String,
    description: String,
    buttonLabel: String,
    onClick: () -> Unit,
) {
    SaraGlassCard {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = SaraCyan,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = SaraTextSecondary,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onClick,
                    colors = ButtonDefaults.buttonColors(containerColor = SaraViolet),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text(text = buttonLabel, color = Color.White)
                }
            }
        }
    }
}

private fun checkIgnoringBatteryOptimizations(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun openSettingsSafe(context: Context, intent: Intent): Boolean {
    return runCatching {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
