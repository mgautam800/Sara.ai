package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.cloud.CloudSyncState
import com.example.core.automation.StepStatus
import com.example.core.model.AssistantState
import com.example.core.model.EffectiveRunMode
import com.example.ui.components.LiveListeningWaveform
import com.example.ui.components.LiveTaskPanel
import com.example.ui.components.SaraGlassCard
import com.example.ui.components.SaraOutlinedTextField
import com.example.ui.components.SaraVoiceOrb
import com.example.ui.components.toOrbState
import com.example.ui.state.MainUiState
import com.example.ui.theme.SaraAmber
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraOutline
import com.example.ui.theme.SaraSurface
import com.example.ui.theme.SaraSurfaceElevated
import com.example.ui.theme.SaraTextMuted
import com.example.ui.theme.SaraTextSecondary
import com.example.ui.theme.SaraViolet

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeDashboardScreen(
    uiState: MainUiState,
    onSaraStartClick: () -> Unit,
    onCommandInputChange: (String) -> Unit,
    onSubmitCommand: () -> Unit,
    onEmergencyStop: () -> Unit,
    onResumeCore: () -> Unit,
    onNewChat: () -> Unit = {},
    onPickPhotoAttachment: () -> Unit = {},
    onClearAttachment: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onOpenLiveControl: () -> Unit = {},
    onOpenTaskHistory: () -> Unit = {},
    onOpenAgents: () -> Unit = {},
    onOpenAiProviderSettings: () -> Unit = {},
    onOpenPermissions: () -> Unit = {},
    onOpenPrivacySecurity: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenBatteryOptimization: () -> Unit = {},
    onOpenScreenshotViewer: () -> Unit = {},
    onOpenGeminiLive: () -> Unit = {},
    onPauseLiveTask: () -> Unit = {},
    onResumeLiveTask: () -> Unit = {},
    onApproveTaskStep: () -> Unit = {},
    onRejectTaskStep: () -> Unit = {},
    onOpenWebConsole: () -> Unit = {},
    onSpeakLatestResponse: () -> Unit = {},
    onOpenCameraVision: () -> Unit = {},
    onSyncNow: () -> Unit = {},
    onSignInGoogle: () -> Unit = {},
) {
    val orbState = uiState.assistantState.toOrbState(hasError = uiState.lastCommandError)
    val audioLevel = uiState.audioLevel
    val focusManager = LocalFocusManager.current
    var showMenu by remember { mutableStateOf(false) }

    val hasStreamingBubble = uiState.streamingMessageText.isNotBlank() &&
        uiState.assistantState == AssistantState.THINKING
    val showLiveTask = uiState.liveTaskState.isRunning ||
        uiState.liveTaskState.steps.any { it.status == StepStatus.WAITING_APPROVAL } ||
        !uiState.pendingTaskApprovalPrompt.isNullOrBlank()
    val displayText = if (hasStreamingBubble) uiState.streamingMessageText else uiState.liveResponseText

    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Minimal Top Bar with SARA Title and 3-Dot Options Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge.merge(
                        TextStyle(
                            brush = Brush.horizontalGradient(
                                colors = listOf(SaraCyan, SaraViolet, SaraEmerald),
                            ),
                            fontWeight = FontWeight.Bold,
                        ),
                    ),
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenCameraVision,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_camera_vision_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = "Open SARA AI Camera Vision",
                            tint = if (uiState.isCameraActive || uiState.isBackgroundCameraActive) SaraEmerald else SaraCyan,
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("home_menu_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "Options and Settings",
                                tint = SaraCyan,
                            )
                        }

                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("New Chat / Clear Screen") },
                                leadingIcon = { Icon(Icons.Filled.AddComment, contentDescription = null) },
                                onClick = { showMenu = false; onNewChat() },
                            )
                            DropdownMenuItem(
                                text = { Text("AI Camera Vision (Front & Back)") },
                                leadingIcon = { Icon(Icons.Filled.CameraAlt, contentDescription = null) },
                                onClick = { showMenu = false; onOpenCameraVision() },
                            )
                            HorizontalDivider(color = SaraOutline.copy(alpha = 0.5f))
                            DropdownMenuItem(
                                text = { Text("App Settings") },
                                leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                                onClick = { showMenu = false; onOpenSettings() },
                            )
                            DropdownMenuItem(
                                text = { Text("Live Automation Control") },
                                leadingIcon = { Icon(Icons.Filled.SmartToy, contentDescription = null) },
                                onClick = { showMenu = false; onOpenLiveControl() },
                            )
                            DropdownMenuItem(
                                text = { Text("Personal Memory Vault") },
                                leadingIcon = { Icon(Icons.Filled.Memory, contentDescription = null) },
                                onClick = { showMenu = false; onOpenMemory() },
                            )
                            DropdownMenuItem(
                                text = { Text("Task History") },
                                leadingIcon = { Icon(Icons.Filled.History, contentDescription = null) },
                                onClick = { showMenu = false; onOpenTaskHistory() },
                            )
                            DropdownMenuItem(
                                text = { Text("AI Agents Dashboard") },
                                leadingIcon = { Icon(Icons.Filled.Psychology, contentDescription = null) },
                                onClick = { showMenu = false; onOpenAgents() },
                            )
                            DropdownMenuItem(
                                text = { Text("AI Provider & Voice") },
                                leadingIcon = { Icon(Icons.Filled.Hub, contentDescription = null) },
                                onClick = { showMenu = false; onOpenAiProviderSettings() },
                            )
                            DropdownMenuItem(
                                text = { Text("Permissions Dashboard") },
                                leadingIcon = { Icon(Icons.Filled.AdminPanelSettings, contentDescription = null) },
                                onClick = { showMenu = false; onOpenPermissions() },
                            )
                            DropdownMenuItem(
                                text = { Text("Privacy & Security") },
                                leadingIcon = { Icon(Icons.Filled.Security, contentDescription = null) },
                                onClick = { showMenu = false; onOpenPrivacySecurity() },
                            )
                            DropdownMenuItem(
                                text = { Text("Diagnostics & Self-Heal") },
                                leadingIcon = { Icon(Icons.Filled.HealthAndSafety, contentDescription = null) },
                                onClick = { showMenu = false; onOpenDiagnostics() },
                            )
                            DropdownMenuItem(
                                text = { Text("Battery Optimization") },
                                leadingIcon = { Icon(Icons.Filled.BatteryChargingFull, contentDescription = null) },
                                onClick = { showMenu = false; onOpenBatteryOptimization() },
                            )
                            DropdownMenuItem(
                                text = { Text("Screenshot Gallery") },
                                leadingIcon = { Icon(Icons.Filled.Screenshot, contentDescription = null) },
                                onClick = { showMenu = false; onOpenScreenshotViewer() },
                            )
                            DropdownMenuItem(
                                text = { Text("Hybrid Web Console") },
                                leadingIcon = { Icon(Icons.Filled.Web, contentDescription = null) },
                                onClick = { showMenu = false; onOpenWebConsole() },
                            )
                        }
                    }
                }
            }

            // Center Scrollable Area: Voice Orb + Live Task / Response (Clean & Focused)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "Bolein ya Command Type Karein",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SaraTextSecondary,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(20.dp))

                SaraVoiceOrb(
                    orbState = orbState,
                    audioLevel = audioLevel,
                    onOrbClick = onSaraStartClick,
                    orbSize = 168.dp,
                )
                Spacer(modifier = Modifier.height(12.dp))
                LiveListeningWaveform(
                    orbState = orbState,
                    audioLevel = audioLevel,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = uiState.assistantState.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = SaraCyan,
                    modifier = Modifier.testTag("assistant_state_label"),
                )

                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val isOnlineMode = uiState.effectiveRunMode == EffectiveRunMode.ONLINE
                    val serverLabel = if (uiState.backgroundServerState.isRunning) {
                        "Server :${uiState.backgroundServerState.port} • ${uiState.effectiveRunMode.badge}"
                    } else {
                        "Hybrid ${uiState.effectiveRunMode.badge}"
                    }
                    Surface(
                        onClick = onOpenAiProviderSettings,
                        shape = RoundedCornerShape(20.dp),
                        color = SaraSurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            (if (isOnlineMode) SaraEmerald else SaraAmber).copy(alpha = 0.55f),
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_server_status_badge"),
                    ) {
                        Text(
                            text = serverLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOnlineMode) SaraEmerald else SaraAmber,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }

                    val cloudSignedIn = uiState.cloudUser != null
                    val cloudLabel = when (val sync = uiState.cloudSyncState) {
                        is CloudSyncState.SignedOut -> "Cloud Sync: Sign In"
                        is CloudSyncState.Syncing -> "Cloud Syncing..."
                        is CloudSyncState.Active -> "Cloud Synced (${sync.syncedMemories})"
                        is CloudSyncState.OfflineCached -> "Offline Cached (${sync.syncedMemories})"
                        is CloudSyncState.Error -> "Sync Retry"
                    }
                    Surface(
                        onClick = if (cloudSignedIn) onSyncNow else onSignInGoogle,
                        shape = RoundedCornerShape(20.dp),
                        color = SaraSurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            (if (cloudSignedIn) SaraCyan else SaraViolet).copy(alpha = 0.55f),
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_cloud_sync_badge"),
                    ) {
                        Text(
                            text = cloudLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (cloudSignedIn) SaraCyan else SaraViolet,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }

                    val isSystemVoiceReady = uiState.overlayState.isAccessibilityConnected ||
                        uiState.serviceHealth.serviceState == com.example.services.BackgroundServiceState.RUNNING_LISTENING
                    if (isSystemVoiceReady) {
                        Surface(
                            onClick = onOpenLiveControl,
                            shape = RoundedCornerShape(20.dp),
                            color = SaraSurfaceElevated,
                            border = BorderStroke(1.dp, SaraEmerald.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("home_voice_control_badge"),
                        ) {
                            Text(
                                text = "Voice Control Ready • ${uiState.deviceCapabilities.formFactor.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = SaraEmerald,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = uiState.voiceStatus.partialTranscript.isNotBlank() && uiState.voiceStatus.isListening,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Text(
                        text = "\"${uiState.voiceStatus.partialTranscript}\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SaraCyan,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        textAlign = TextAlign.Center,
                    )
                }

                AnimatedVisibility(visible = showLiveTask, enter = fadeIn(), exit = fadeOut()) {
                    Box(modifier = Modifier.padding(top = 14.dp)) {
                        LiveTaskPanel(
                            taskState = uiState.liveTaskState,
                            onPause = onPauseLiveTask,
                            onResume = onResumeLiveTask,
                            onStop = onEmergencyStop,
                            pendingApprovalPrompt = uiState.pendingTaskApprovalPrompt,
                            onApproveStep = onApproveTaskStep,
                            onRejectStep = onRejectTaskStep,
                        )
                    }
                }

                AnimatedVisibility(visible = displayText.isNotBlank(), enter = fadeIn(), exit = fadeOut()) {
                    Box(modifier = Modifier.padding(top = 14.dp)) {
                        SaraGlassCard(
                            borderColor = if (uiState.lastCommandError) SaraViolet else SaraCyan.copy(alpha = 0.6f),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = SaraCyan,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "SARA",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SaraCyan,
                                    )
                                    if (uiState.lastResponseLatencyMs > 0L) {
                                        Text(
                                            text = "• ${uiState.lastResponseLatencyMs}ms • ${uiState.effectiveRunMode.badge}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SaraEmerald,
                                            modifier = Modifier.testTag("response_latency_badge"),
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = onSpeakLatestResponse,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("speak_latest_response_button"),
                                    ) {
                                        Icon(
                                            imageVector = if (uiState.voiceStatus.isSpeaking) Icons.Filled.Stop else Icons.Filled.VolumeUp,
                                            contentDescription = if (uiState.voiceStatus.isSpeaking) "Stop speaking" else "Speak response aloud",
                                            tint = SaraCyan,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = onNewChat,
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Clear response",
                                            tint = SaraTextMuted,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            Text(
                                text = displayText,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.testTag("live_response_text"),
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = !uiState.selectedAttachmentUri.isNullOrBlank(),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Box(modifier = Modifier.padding(top = 12.dp)) {
                        SaraGlassCard(borderColor = SaraCyan.copy(alpha = 0.6f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AsyncImage(
                                        model = uiState.selectedAttachmentUri,
                                        contentDescription = "Selected attachment",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(MaterialTheme.shapes.small),
                                    )
                                    Text(
                                        text = "Photo attached",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SaraCyan,
                                    )
                                }
                                IconButton(
                                    onClick = onClearAttachment,
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "Remove attachment")
                                }
                            }
                        }
                    }
                }

                if (uiState.isEmergencyStopped) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onResumeCore,
                        colors = ButtonDefaults.buttonColors(containerColor = SaraEmerald),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("resume_core_button"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.Black)
                        Spacer(modifier = Modifier.padding(4.dp))
                        Text(
                            text = stringResource(R.string.home_resume_core),
                            color = Color.Black,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Anchored Bottom Keypad Pill
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = SaraSurfaceElevated,
                border = BorderStroke(1.dp, SaraCyan.copy(alpha = 0.4f)),
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = onPickPhotoAttachment,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("attach_photo_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AttachFile,
                            contentDescription = "Attach photo via Photo Picker",
                            tint = SaraCyan,
                        )
                    }

                    SaraOutlinedTextField(
                        value = uiState.commandInput,
                        onValueChange = onCommandInputChange,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.command_input_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = SaraTextMuted,
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        onKeyboardAction = {
                            focusManager.clearFocus()
                            onSubmitCommand()
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("command_input_field"),
                    )

                    FilledIconButton(
                        onClick = {
                            focusManager.clearFocus()
                            onSaraStartClick()
                        },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = when {
                                uiState.voiceStatus.isListening -> SaraCyan
                                uiState.assistantState == AssistantState.THINKING || uiState.voiceStatus.isSpeaking -> SaraAmber
                                else -> SaraViolet
                            },
                            contentColor = if (uiState.voiceStatus.isListening) Color.Black else Color.White,
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("sara_start_button"),
                    ) {
                        Icon(
                            imageVector = when {
                                uiState.voiceStatus.isListening || uiState.assistantState == AssistantState.THINKING || uiState.voiceStatus.isSpeaking -> Icons.Filled.Stop
                                else -> Icons.Filled.Mic
                            },
                            contentDescription = stringResource(R.string.sara_start),
                        )
                    }

                    if (uiState.commandInput.isNotBlank() || !uiState.selectedAttachmentUri.isNullOrBlank()) {
                        FilledIconButton(
                            onClick = {
                                focusManager.clearFocus()
                                onSubmitCommand()
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = SaraCyan,
                                contentColor = Color.Black,
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("command_send_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = stringResource(R.string.cd_send_command),
                            )
                        }
                    } else {
                        FilledIconButton(
                            onClick = onOpenGeminiLive,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = SaraSurface,
                                contentColor = SaraCyan,
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("gemini_live_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GraphicEq,
                                contentDescription = "Open SARA Live Voice Mode",
                            )
                        }
                    }
                }
            }
        }
    }
}
