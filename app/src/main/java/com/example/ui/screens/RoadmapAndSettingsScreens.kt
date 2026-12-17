package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.LanguageMode
import com.example.core.model.OperatingMode
import com.example.core.model.VoiceGender
import com.example.core.voice.VoiceProfileManager
import com.example.ui.components.BackgroundServiceStatusCard
import com.example.ui.components.SaraGlassCard
import com.example.ui.components.SaraOutlinedTextField
import com.example.ui.state.MainUiState
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraTextSecondary
import com.example.ui.theme.SaraViolet
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppSettingsScreen(
    uiState: MainUiState,
    onSelectLanguage: (LanguageMode) -> Unit,
    onSelectMode: (OperatingMode) -> Unit,
    onSelectVoiceGender: (VoiceGender) -> Unit,
    onChangeSpeechSpeed: (Float) -> Unit,
    onChangeSpeechPitch: (Float) -> Unit,
    onToggleSpeakAloud: (Boolean) -> Unit,
    onToggleMicPrivacy: (Boolean) -> Unit = {},
    onToggleWakeWord: (Boolean) -> Unit = {},
    onToggleContinuousHandsFree: (Boolean) -> Unit = {},
    onToggleNotifyOnBoot: (Boolean) -> Unit = {},
    onToggleMemoryContext: (Boolean) -> Unit = {},
    onSaveVoiceProfile: (String) -> Unit = {},
    onStartService: () -> Unit = {},
    onPauseService: () -> Unit = {},
    onResumeService: () -> Unit = {},
    onStopService: () -> Unit = {},
    onOpenBatteryOptimization: () -> Unit = {},
    onOpenScreenshotTools: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenAiProviderSettings: () -> Unit = {},
    onOpenPermissionsDashboard: () -> Unit = {},
    onOpenPrivacySecurity: () -> Unit = {},
    onOpenTaskHistory: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    val focusManager = LocalFocusManager.current
    var phraseInput by remember(uiState.enrolledVoicePhrase) {
        mutableStateOf(uiState.enrolledVoicePhrase)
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back_button),
                    )
                }
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                )
            }

            BackgroundServiceStatusCard(
                serviceHealth = uiState.serviceHealth,
                onStartService = onStartService,
                onPauseService = onPauseService,
                onResumeService = onResumeService,
                onStopService = onStopService,
            )

            SaraGlassCard {
                Text(
                    text = "Skydive Control Centers",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onOpenAiProviderSettings,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_ai_provider_btn"),
                    ) {
                        Icon(Icons.Filled.Hub, contentDescription = null)
                        Spacer(modifier = Modifier.padding(4.dp))
                        Text("AI Provider & Voice Settings")
                    }
                    OutlinedButton(
                        onClick = onOpenPermissionsDashboard,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_permissions_btn"),
                    ) {
                        Icon(Icons.Filled.AdminPanelSettings, contentDescription = null)
                        Spacer(modifier = Modifier.padding(4.dp))
                        Text("Permissions Dashboard")
                    }
                    OutlinedButton(
                        onClick = onOpenPrivacySecurity,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_privacy_security_btn"),
                    ) {
                        Icon(Icons.Filled.Security, contentDescription = null)
                        Spacer(modifier = Modifier.padding(4.dp))
                        Text("Privacy & Security Controls")
                    }
                    OutlinedButton(
                        onClick = onOpenTaskHistory,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_task_history_btn"),
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null)
                        Spacer(modifier = Modifier.padding(4.dp))
                        Text("Task History (${uiState.persistedTaskHistory.size})")
                    }
                }
            }

            SaraGlassCard(borderColor = if (uiState.voiceProfileEnrolled) SaraEmerald else SaraViolet.copy(alpha = 0.5f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = SaraCyan)
                        Text(
                            text = "Voice Passphrase & Security",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (uiState.voiceProfileEnrolled) {
                            "Enrolled Phrase Active: \"${uiState.enrolledVoicePhrase}\""
                        } else {
                            "Set your personal voice phrase (e.g. \"Hey SARA mera naam Gautam hai\") for in-app SARA verification."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (uiState.voiceProfileEnrolled) SaraEmerald else SaraTextSecondary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SaraOutlinedTextField(
                        value = phraseInput,
                        onValueChange = { phraseInput = it },
                        label = { Text("Personal Voice Passphrase") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("voice_passphrase_input"),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            if (phraseInput.isNotBlank()) onSaveVoiceProfile(phraseInput)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SaraViolet),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_voice_passphrase_btn"),
                    ) {
                        Text("Save Voice Passphrase", color = Color.White)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = VoiceProfileManager.android15SecurityExplanation(),
                        style = MaterialTheme.typography.labelSmall,
                        color = SaraTextSecondary,
                    )
                }

                SaraGlassCard {
                    Text(
                        text = "Android 15 System Tools & Diagnostics",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onOpenBatteryOptimization,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_battery_guide_btn"),
                        ) {
                            Icon(Icons.Filled.BatteryChargingFull, contentDescription = null)
                            Spacer(modifier = Modifier.padding(4.dp))
                            Text("Nothing Phone & Battery Optimization")
                        }
                        OutlinedButton(
                            onClick = onOpenScreenshotTools,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_screenshot_btn"),
                        ) {
                            Icon(Icons.Filled.Screenshot, contentDescription = null)
                            Spacer(modifier = Modifier.padding(4.dp))
                            Text("Screenshot Capture & Gallery (${uiState.screenshots.size})")
                        }
                        OutlinedButton(
                            onClick = onOpenDiagnostics,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_diagnostics_btn"),
                        ) {
                            Icon(Icons.Filled.HealthAndSafety, contentDescription = null)
                            Spacer(modifier = Modifier.padding(4.dp))
                            Text("SARA Diagnostics & Health Check")
                        }
                    }
                }

                SaraGlassCard {
                    Text(
                        text = stringResource(R.string.settings_mode_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OperatingMode.entries.forEach { mode ->
                            FilterChip(
                                selected = uiState.operatingMode == mode,
                                onClick = { onSelectMode(mode) },
                                label = { Text(mode.title) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SaraViolet.copy(alpha = 0.25f),
                                    selectedLabelColor = Color.White,
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_mode_${mode.name.lowercase()}"),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = uiState.operatingMode.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = SaraTextSecondary,
                    )
                }

                SaraGlassCard {
                    Text(
                        text = stringResource(R.string.settings_language_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LanguageMode.entries.forEach { mode ->
                            FilterChip(
                                selected = uiState.languageMode == mode,
                                onClick = { onSelectLanguage(mode) },
                                label = { Text(mode.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SaraViolet.copy(alpha = 0.25f),
                                    selectedLabelColor = Color.White,
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_lang_${mode.name.lowercase()}"),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = uiState.languageMode.sampleGreeting,
                        style = MaterialTheme.typography.bodySmall,
                        color = SaraCyan,
                    )
                }

                SaraGlassCard {
                    Text(
                        text = "Privacy, Wake Mode & Memory Context",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsToggleRow(
                        label = "Microphone Access Allowed (Privacy Switch)",
                        checked = uiState.micPrivacyEnabled,
                        onCheckedChange = onToggleMicPrivacy,
                        testTag = "toggle_mic_privacy",
                    )
                    SettingsToggleRow(
                        label = "Continuous Hands-Free Voice Loop",
                        checked = uiState.continuousHandsFreeMode,
                        onCheckedChange = onToggleContinuousHandsFree,
                        testTag = "toggle_continuous_handsfree",
                    )
                    SettingsToggleRow(
                        label = "Hey SARA Wake-Phrase Detection",
                        checked = uiState.wakeWordEnabled,
                        onCheckedChange = onToggleWakeWord,
                        testTag = "toggle_wake_word",
                    )
                    SettingsToggleRow(
                        label = "Show Reboot Recovery Notification",
                        checked = uiState.notifyOnBoot,
                        onCheckedChange = onToggleNotifyOnBoot,
                        testTag = "toggle_boot_notify",
                    )
                    SettingsToggleRow(
                        label = "Use Approved Memory in AI Answers",
                        checked = uiState.useMemoryInContext,
                        onCheckedChange = onToggleMemoryContext,
                        testTag = "toggle_memory_context",
                    )
                }

                SaraGlassCard {
                    Text(
                        text = stringResource(R.string.settings_voice_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsToggleRow(
                        label = stringResource(R.string.settings_voice_toggle),
                        checked = uiState.speakResponsesAloud,
                        onCheckedChange = onToggleSpeakAloud,
                        testTag = "toggle_speak_aloud",
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VoiceGender.entries.forEach { gender ->
                            FilterChip(
                                selected = uiState.voiceGender == gender,
                                onClick = { onSelectVoiceGender(gender) },
                                label = { Text(gender.label) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Column {
                        Text(
                            text = String.format(Locale.US, "Speaking Speed: %.2fx", uiState.speechSpeed),
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Slider(
                            value = uiState.speechSpeed,
                            onValueChange = onChangeSpeechSpeed,
                            valueRange = 0.6f..1.6f,
                            colors = SliderDefaults.colors(
                                thumbColor = SaraCyan,
                                activeTrackColor = SaraViolet,
                            ),
                        )
                        Text(
                            text = String.format(Locale.US, "Speaking Pitch: %.2fx", uiState.speechPitch),
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Slider(
                            value = uiState.speechPitch,
                            onValueChange = onChangeSpeechPitch,
                            valueRange = 0.7f..1.4f,
                            colors = SliderDefaults.colors(
                                thumbColor = SaraCyan,
                                activeTrackColor = SaraViolet,
                            ),
                        )
                    }
                }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}
