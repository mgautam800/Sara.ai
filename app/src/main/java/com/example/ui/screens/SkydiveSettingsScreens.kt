package com.example.ui.screens

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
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
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.cloud.CloudSyncState
import com.example.core.model.EffectiveRunMode
import com.example.core.model.LanguageMode
import com.example.core.model.OperatingMode
import com.example.core.model.VoiceGender
import com.example.core.voice.VoiceProfileManager
import com.example.ui.components.SaraGlassCard
import com.example.ui.components.SaraOutlinedTextField
import com.example.ui.state.MainUiState
import com.example.ui.theme.SaraAmber
import com.example.ui.theme.SaraCrimson
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraTextSecondary
import com.example.ui.theme.SaraViolet
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiProviderSettingsScreen(
    uiState: MainUiState,
    onSelectMode: (OperatingMode) -> Unit,
    onSelectLanguage: (LanguageMode) -> Unit,
    onSelectVoiceGender: (VoiceGender) -> Unit,
    onChangeSpeechSpeed: (Float) -> Unit,
    onChangeSpeechPitch: (Float) -> Unit,
    onToggleSpeakAloud: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSaveLocalAiConfig: (String, String, Boolean) -> Unit = { _, _, _ -> },
    onTestLocalAiServer: () -> Unit = {},
    onToggleBackgroundServer: (Boolean) -> Unit = {},
    onOpenWebConsole: () -> Unit = {},
    onSignInGoogle: () -> Unit = {},
    onSignOutGoogle: () -> Unit = {},
    onSyncNowToCloud: () -> Unit = {},
    onRestartBackgroundServer: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val isOnline = uiState.effectiveRunMode == EffectiveRunMode.ONLINE
    var endpointDraft by remember(uiState.localAiEndpoint) { mutableStateOf(uiState.localAiEndpoint) }
    var modelDraft by remember(uiState.localAiModel) { mutableStateOf(uiState.localAiModel) }
    val serverRunning = uiState.backgroundServerState.isRunning
    val serverUrl = uiState.backgroundServerState.baseUrl

    SettingsSubScreenScaffold(
        title = "AI Provider & Voice Engine",
        subtitle = "Active Pipeline: ${uiState.effectiveRunMode.badge} (${uiState.networkStatus.transportLabel})",
        backTestTag = "ai_provider_back",
        onBack = onBack,
    ) {
        SaraGlassCard(borderColor = if (isOnline) SaraEmerald else SaraAmber) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (isOnline) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                    contentDescription = null,
                    tint = if (isOnline) SaraEmerald else SaraAmber,
                )
                Column {
                    Text(
                        text = if (isOnline) "Online Gemini AI Connected" else "Offline Local Engine Active",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (isOnline) {
                            "Authenticated via Firebase App Check with automatic local server failover."
                        } else {
                            "Zero cloud traffic. Uses on-device automation + optional local llama.cpp HTTP server."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = SaraTextSecondary,
                    )
                }
            }
        }

        val cloudUser = uiState.cloudUser
        SaraGlassCard(borderColor = if (cloudUser != null) SaraCyan else SaraViolet.copy(alpha = 0.7f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudSync,
                    contentDescription = null,
                    tint = if (cloudUser != null) SaraCyan else SaraViolet,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Firebase Cloud Sync & Google Auth",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = if (cloudUser != null) {
                            "${cloudUser.displayName} (${cloudUser.email.ifBlank { cloudUser.uid }})"
                        } else {
                            "Signed out — Local Room & Offline Queue active"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (cloudUser != null) SaraEmerald else SaraTextSecondary,
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            val syncDescription = when (val sync = uiState.cloudSyncState) {
                is CloudSyncState.SignedOut ->
                    "Online & offline seamlessly synced via Firestore persistent cache once you sign in."
                is CloudSyncState.Syncing ->
                    "Syncing profile, memories & sessions with Cloud Firestore..."
                is CloudSyncState.Active ->
                    "Synced live (${sync.syncedMemories} memories, ${sync.syncedConversations} conversations)"
                is CloudSyncState.OfflineCached ->
                    "Offline cache active (${sync.syncedMemories} memories cached) — auto-syncs on reconnect"
                is CloudSyncState.Error -> sync.message
            }
            Text(
                text = syncDescription,
                style = MaterialTheme.typography.bodySmall,
                color = SaraTextSecondary,
            )
            uiState.cloudAuthError?.takeIf { it.isNotBlank() }?.let { err ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = err,
                    style = MaterialTheme.typography.labelSmall,
                    color = SaraAmber,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            if (cloudUser == null) {
                Button(
                    onClick = onSignInGoogle,
                    enabled = !uiState.isSigningInWithGoogle,
                    colors = ButtonDefaults.buttonColors(containerColor = SaraCyan),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("cloud_google_signin_btn"),
                ) {
                    Text(
                        text = if (uiState.isSigningInWithGoogle) "Connecting Google..." else "Sign in with Google",
                        color = Color.Black,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onSyncNowToCloud,
                        colors = ButtonDefaults.buttonColors(containerColor = SaraCyan),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("cloud_sync_now_btn"),
                    ) {
                        Text("Sync Now", color = Color.Black)
                    }
                    OutlinedButton(
                        onClick = onSignOutGoogle,
                        border = BorderStroke(1.dp, SaraAmber.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("cloud_signout_btn"),
                    ) {
                        Text("Sign Out", color = SaraAmber)
                    }
                }
            }
        }

        SaraGlassCard(borderColor = if (serverRunning) SaraCyan else SaraAmber) {
            Text(
                text = "SARA Background HTTP Backend",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(6.dp))
            TogglePreferenceRow(
                label = "Run Local HTTP Backend (${uiState.backgroundServerPort})",
                checked = uiState.backgroundServerEnabled,
                onCheckedChange = onToggleBackgroundServer,
                testTag = "ai_bg_server_switch",
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (serverRunning) {
                    "Listening at $serverUrl • Handled ${uiState.backgroundServerState.requestCount} requests"
                } else {
                    uiState.backgroundServerState.lastError ?: "Background HTTP server is stopped."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (serverRunning) SaraEmerald else SaraTextSecondary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onOpenWebConsole,
                colors = ButtonDefaults.buttonColors(containerColor = SaraCyan),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("ai_open_inapp_web_btn"),
            ) {
                Text("Open In-App Hybrid Console (APK Bridge)", color = Color.Black)
            }
            if (serverRunning) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        launchSettingsIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse(serverUrl)))
                    },
                    border = BorderStroke(1.dp, SaraCyan.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("ai_open_web_btn"),
                ) {
                    Text("Open SARA Web UI in Browser")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    onRestartBackgroundServer()
                    onSyncNowToCloud()
                },
                border = BorderStroke(1.dp, SaraEmerald.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("ai_restart_bg_server_btn"),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, tint = SaraEmerald)
                Spacer(modifier = Modifier.padding(4.dp))
                Text("Restart Server & Sync Queue", color = SaraEmerald)
            }
        }

        SaraGlassCard(borderColor = SaraViolet.copy(alpha = 0.6f)) {
            Text(
                text = "Local AI Server (llama.cpp / OpenAI-Compatible)",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(6.dp))
            TogglePreferenceRow(
                label = "Enable Local LLM Failover & Offline AI",
                checked = uiState.localAiEnabled,
                onCheckedChange = { enabled ->
                    onSaveLocalAiConfig(endpointDraft, modelDraft, enabled)
                },
                testTag = "ai_local_enabled_switch",
            )
            Spacer(modifier = Modifier.height(8.dp))
            SaraOutlinedTextField(
                value = endpointDraft,
                onValueChange = { endpointDraft = it },
                label = { Text("Server Endpoint URL") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_local_endpoint_input"),
            )
            Spacer(modifier = Modifier.height(8.dp))
            SaraOutlinedTextField(
                value = modelDraft,
                onValueChange = { modelDraft = it },
                label = { Text("Model Name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_local_model_input"),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = {
                    focusManager.clearFocus()
                    onSaveLocalAiConfig(endpointDraft, modelDraft, uiState.localAiEnabled)
                    onTestLocalAiServer()
                },
                enabled = !uiState.isTestingLocalAi,
                colors = ButtonDefaults.buttonColors(containerColor = SaraViolet),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("ai_local_test_btn"),
            ) {
                Text(
                    text = if (uiState.isTestingLocalAi) "Testing Local Server..." else "Save & Test Local Server",
                    color = Color.White,
                )
            }
            uiState.localAiHealth?.let { health ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = health.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (health.reachable) SaraEmerald else SaraAmber,
                )
            }
        }

        SaraGlassCard {
            Text(text = stringResource(R.string.settings_mode_section), style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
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
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(text = uiState.operatingMode.subtitle, style = MaterialTheme.typography.bodySmall, color = SaraTextSecondary)
        }

        SaraGlassCard {
            Text(text = stringResource(R.string.settings_language_section), style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LanguageMode.entries.forEach { lang ->
                    FilterChip(
                        selected = uiState.languageMode == lang,
                        onClick = { onSelectLanguage(lang) },
                        label = { Text(lang.displayName) },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(text = uiState.languageMode.sampleGreeting, style = MaterialTheme.typography.bodySmall, color = SaraCyan)
        }

        SaraGlassCard {
            Text(text = stringResource(R.string.settings_voice_section), style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            TogglePreferenceRow(
                label = stringResource(R.string.settings_voice_toggle),
                checked = uiState.speakResponsesAloud,
                onCheckedChange = onToggleSpeakAloud,
                testTag = "ai_settings_tts_toggle",
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VoiceGender.entries.forEach { gender ->
                    FilterChip(
                        selected = uiState.voiceGender == gender,
                        onClick = { onSelectVoiceGender(gender) },
                        label = { Text(gender.label) },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = String.format(Locale.US, "Speaking Speed: %.2fx", uiState.speechSpeed), style = MaterialTheme.typography.labelMedium)
            Slider(
                value = uiState.speechSpeed,
                onValueChange = onChangeSpeechSpeed,
                valueRange = 0.6f..1.6f,
                colors = SliderDefaults.colors(thumbColor = SaraCyan, activeTrackColor = SaraViolet),
            )
            Text(text = String.format(Locale.US, "Speaking Pitch: %.2fx", uiState.speechPitch), style = MaterialTheme.typography.labelMedium)
            Slider(
                value = uiState.speechPitch,
                onValueChange = onChangeSpeechPitch,
                valueRange = 0.7f..1.4f,
                colors = SliderDefaults.colors(thumbColor = SaraCyan, activeTrackColor = SaraViolet),
            )
        }
    }
}

@Composable
fun PermissionsDashboardScreen(
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenScreenshotSetup: () -> Unit,
    onOpenBatteryGuide: () -> Unit,
    onBack: () -> Unit,
    onRequestCameraPermission: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else {
        NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    val batteryExempt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isIgnoringBatteryOptimizations(context.packageName) == true
    } else {
        true
    }
    val accessibilityEnabled = run {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        am?.isEnabled == true && am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == context.packageName }
    }

    SettingsSubScreenScaffold(
        title = "Permissions Dashboard",
        subtitle = "Transparent Android 15 permission rationale & live audit",
        backTestTag = "permissions_dashboard_back",
        onBack = onBack,
    ) {
        PermissionItemCard(
            title = "Microphone (RECORD_AUDIO)",
            granted = micGranted,
            statusText = if (micGranted) "Granted" else "Not Granted",
            rationale = "Required only when you tap Mic/Live Voice or start the Foreground Voice Service to hear Hindi, English & Hinglish commands.",
            actionLabel = if (micGranted) "Open App Permissions" else "Grant Microphone Access",
            testTag = "perm_mic_btn",
            onAction = {
                if (micGranted) {
                    launchSettingsIntent(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                } else {
                    onRequestMicPermission()
                }
            },
        )

        PermissionItemCard(
            title = "Camera Vision (CAMERA • Front & Back)",
            granted = cameraGranted,
            statusText = if (cameraGranted) "Granted" else "Not Granted",
            rationale = "Allows SARA to see objects, mobile devices, text (OCR), and scenes via Front, Back, or user-controlled Background Camera.",
            actionLabel = if (cameraGranted) "Open Camera Permissions" else "Grant Camera Access",
            testTag = "perm_camera_btn",
            onAction = {
                if (cameraGranted) {
                    launchSettingsIntent(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                } else {
                    onRequestCameraPermission()
                }
            },
        )

        PermissionItemCard(
            title = "Notifications (POST_NOTIFICATIONS)",
            granted = notificationsGranted,
            statusText = if (notificationsGranted) "Enabled" else "Required for Background Voice",
            rationale = "Android 15 requires a visible persistent notification whenever microphone or screen-capture services run.",
            actionLabel = if (notificationsGranted) "Notification Settings" else "Allow Notifications",
            testTag = "perm_notif_btn",
            onAction = {
                if (!notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    onRequestNotificationPermission()
                } else {
                    launchSettingsIntent(
                        context,
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                }
            },
        )

        PermissionItemCard(
            title = "Screen Capture (MediaProjection)",
            granted = false,
            statusText = "Per-Session User Consent",
            rationale = "Used only when you request screenshot capture or screen understanding. Android revokes projection when you stop capture.",
            actionLabel = "Open Screen Capture Setup",
            testTag = "perm_screen_btn",
            onAction = onOpenScreenshotSetup,
        )

        PermissionItemCard(
            title = "Accessibility Service (Computer Control)",
            granted = accessibilityEnabled,
            statusText = if (accessibilityEnabled) "Active • Cross-App Control Ready" else "Disabled • Tap to Enable",
            rationale = "Enables verified taps, scrolling, search text input, and non-password UI node inspection across apps only after your explicit consent in Android Accessibility Settings.",
            actionLabel = "Open Accessibility Settings",
            testTag = "perm_accessibility_btn",
            onAction = { launchSettingsIntent(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
        )

        PermissionItemCard(
            title = "Battery Optimization (Nothing Phone 1)",
            granted = batteryExempt,
            statusText = if (batteryExempt) "Unrestricted" else "Standard / Optimized",
            rationale = "Helps prevent Nothing OS / Android 15 from aggressively sleeping active foreground voice tasks.",
            actionLabel = "Open Battery Guide",
            testTag = "perm_battery_btn",
            onAction = onOpenBatteryGuide,
        )
    }
}

@Composable
fun PrivacySecuritySettingsScreen(
    uiState: MainUiState,
    onToggleMicPrivacy: (Boolean) -> Unit,
    onToggleConfirmMessages: (Boolean) -> Unit,
    onToggleConfirmSocial: (Boolean) -> Unit,
    onToggleConfirmPurchases: (Boolean) -> Unit,
    onToggleCloudScreenUpload: (Boolean) -> Unit,
    onSaveVoiceProfile: (String) -> Unit,
    onEmergencyStop: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val focusManager = LocalFocusManager.current
    var phraseDraft by remember(uiState.enrolledVoicePhrase) { mutableStateOf(uiState.enrolledVoicePhrase) }

    SettingsSubScreenScaffold(
        title = "Privacy & Security Controls",
        subtitle = "Zero-trust approval gates & user-controlled safety switches",
        backTestTag = "privacy_security_back",
        onBack = onBack,
    ) {
        SaraGlassCard(borderColor = SaraEmerald.copy(alpha = 0.6f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Shield, contentDescription = null, tint = SaraEmerald)
                Text(text = "Sensitive Action Approval Gates", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(modifier = Modifier.height(8.dp))
            TogglePreferenceRow("Microphone Access Allowed (Kill Switch)", uiState.micPrivacyEnabled, onToggleMicPrivacy, "sec_mic_privacy")
            TogglePreferenceRow("Confirm Before Sending Messages", uiState.confirmBeforeMessages, onToggleConfirmMessages, "sec_confirm_messages")
            TogglePreferenceRow("Confirm Before Posting, Liking or Deleting", uiState.confirmBeforeSocialActions, onToggleConfirmSocial, "sec_confirm_social")
            TogglePreferenceRow("Confirm Before Any Payments or Purchases", uiState.confirmBeforePurchases, onToggleConfirmPurchases, "sec_confirm_purchases")
            TogglePreferenceRow("Allow Cloud AI Screen Understanding Upload", uiState.allowCloudScreenUpload, onToggleCloudScreenUpload, "sec_cloud_upload")
        }

        SaraGlassCard(borderColor = SaraViolet.copy(alpha = 0.55f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = SaraCyan)
                Text(text = "In-App Voice Passphrase", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(modifier = Modifier.height(6.dp))
            SaraOutlinedTextField(
                value = phraseDraft,
                onValueChange = { phraseDraft = it },
                label = { Text("Voice Passphrase") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("sec_voice_phrase_input"),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    focusManager.clearFocus()
                    if (phraseDraft.isNotBlank()) onSaveVoiceProfile(phraseDraft)
                },
                colors = ButtonDefaults.buttonColors(containerColor = SaraViolet),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sec_save_phrase_btn"),
            ) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = Color.White)
                Spacer(modifier = Modifier.padding(3.dp))
                Text("Save Voice Passphrase", color = Color.White)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = VoiceProfileManager.android15SecurityExplanation(), style = MaterialTheme.typography.labelSmall, color = SaraTextSecondary)
        }

        Button(
            onClick = onEmergencyStop,
            colors = ButtonDefaults.buttonColors(containerColor = SaraCrimson),
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("sec_emergency_stop_btn"),
        ) {
            Icon(Icons.Filled.StopCircle, contentDescription = null, tint = Color.White)
            Spacer(modifier = Modifier.padding(4.dp))
            Text("GLOBAL EMERGENCY STOP", color = Color.White)
        }
    }
}

@Composable
private fun SettingsSubScreenScaffold(
    title: String,
    subtitle: String,
    backTestTag: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag(backTestTag),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back_button))
                }
                Column {
                    Text(text = title, style = MaterialTheme.typography.headlineSmall)
                    Text(text = subtitle, style = MaterialTheme.typography.labelMedium, color = SaraCyan)
                }
            }
            content()
        }
    }
}

@Composable
private fun PermissionItemCard(
    title: String,
    granted: Boolean,
    statusText: String,
    rationale: String,
    actionLabel: String,
    testTag: String,
    onAction: () -> Unit,
) {
    val accent = if (granted) SaraEmerald else SaraAmber
    SaraGlassCard(borderColor = accent.copy(alpha = 0.55f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = statusText,
                tint = accent,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Text(text = statusText, style = MaterialTheme.typography.labelSmall, color = accent)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = rationale, style = MaterialTheme.typography.bodySmall, color = SaraTextSecondary)
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = onAction,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag(testTag),
        ) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun TogglePreferenceRow(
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
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}

private fun launchSettingsIntent(context: Context, intent: Intent) {
    runCatching {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
