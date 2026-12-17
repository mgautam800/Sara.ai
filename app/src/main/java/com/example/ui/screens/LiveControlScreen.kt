package com.example.ui.screens

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.services.BackgroundServiceState
import com.example.services.SaraAccessibilityService
import com.example.ui.components.LiveTaskPanel
import com.example.ui.components.SaraGlassCard
import com.example.ui.components.SaraOutlinedTextField
import com.example.ui.state.MainUiState
import com.example.ui.theme.SaraAmber
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraSurfaceElevated
import com.example.ui.theme.SaraTextMuted
import com.example.ui.theme.SaraTextSecondary
import com.example.ui.theme.SaraViolet

private data class SystemVoiceShortcut(
    val tag: String,
    val label: String,
    val command: String,
)

private val systemVoiceShortcuts = listOf(
    SystemVoiceShortcut("live_quick_chip_numbers", "Number #", "Number dikhao"),
    SystemVoiceShortcut("live_quick_chip_notifications", "Notifications", "Notifications kholo"),
    SystemVoiceShortcut("live_quick_chip_quick_settings", "Quick Settings", "Quick settings kholo"),
    SystemVoiceShortcut("live_quick_chip_all_apps", "All Apps", "All apps kholo"),
    SystemVoiceShortcut("live_quick_chip_recents", "Recents", "Recent apps kholo"),
    SystemVoiceShortcut("live_quick_chip_next_song", "Next Song", "Next song"),
    SystemVoiceShortcut("live_quick_chip_read_screen", "Screen Padho", "Screen padho"),
    SystemVoiceShortcut("live_quick_chip_home", "Home", "Home jao"),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveControlScreen(
    uiState: MainUiState,
    onCommandInputChange: (String) -> Unit,
    onSubmitCommand: () -> Unit,
    onPauseTask: () -> Unit,
    onResumeTask: () -> Unit,
    onStopTask: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenScreenshotSetup: () -> Unit,
    onOpenTaskHistory: () -> Unit,
    onOpenVoiceOverlay: () -> Unit,
    onApproveTaskStep: () -> Unit = {},
    onRejectTaskStep: () -> Unit = {},
    onToggleOverlayEnabled: (Boolean) -> Unit = {},
    onToggleShowMarkers: (Boolean) -> Unit = {},
    onTogglePersistentVoicePill: (Boolean) -> Unit = {},
    onToggleBackgroundService: () -> Unit = {},
    onExecuteQuickCommand: (String) -> Unit = {},
    onRunSelfHeal: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val accessibilityConnected by SaraAccessibilityService.isConnected.collectAsStateWithLifecycle()
    val activePkg by SaraAccessibilityService.activePackage.collectAsStateWithLifecycle()
    val snapshot by SaraAccessibilityService.latestSnapshot.collectAsStateWithLifecycle()

    val accessibilityManager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    val isAccessibilityEnabled = accessibilityConnected || (accessibilityManager?.isEnabled == true &&
        accessibilityManager.getEnabledAccessibilityServiceList(
            android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK,
        ).any { it.resolveInfo.serviceInfo.packageName == context.packageName })
    val isBackgroundVoiceRunning = uiState.serviceHealth.serviceState == BackgroundServiceState.RUNNING_LISTENING

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isExpandedTablet = maxWidth >= 720.dp

        Column(
            modifier = Modifier
                .widthIn(max = if (isExpandedTablet) 1140.dp else 760.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("live_control_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Live Computer Control",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = "Skydive • ${uiState.effectiveRunMode.badge} • Core: ${uiState.neuralStatusLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        color = SaraCyan,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = onRunSelfHeal,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("live_self_heal_btn"),
                    ) {
                        Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.padding(2.dp))
                        Text("Heal")
                    }
                    OutlinedButton(
                        onClick = onOpenTaskHistory,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("live_open_history_btn"),
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.padding(2.dp))
                        Text("History")
                    }
                }
            }

            if (isExpandedTablet) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        LiveTaskPanel(
                            taskState = uiState.liveTaskState,
                            onPause = onPauseTask,
                            onResume = onResumeTask,
                            onStop = onStopTask,
                            pendingApprovalPrompt = uiState.pendingTaskApprovalPrompt,
                            onApproveStep = onApproveTaskStep,
                            onRejectStep = onRejectTaskStep,
                        )
                        UniversalSystemVoiceControlCard(
                            uiState = uiState,
                            isBackgroundVoiceRunning = isBackgroundVoiceRunning,
                            onToggleBackgroundService = onToggleBackgroundService,
                            onTogglePersistentVoicePill = onTogglePersistentVoicePill,
                            onToggleShowMarkers = onToggleShowMarkers,
                            onExecuteQuickCommand = onExecuteQuickCommand,
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OverlayGuidanceCard(
                            uiState = uiState,
                            onToggleOverlayEnabled = onToggleOverlayEnabled,
                            onToggleShowMarkers = onToggleShowMarkers,
                        )
                        AccessibilityEngineCard(
                            isAccessibilityEnabled = isAccessibilityEnabled,
                            activePkg = activePkg,
                            snapshotElementsCount = snapshot.elements.size,
                            snapshotSummaryLines = snapshot.summaryLines(limit = 5),
                            screenshotsCount = uiState.screenshots.size,
                            onOpenPermissions = onOpenPermissions,
                            onOpenScreenshotSetup = onOpenScreenshotSetup,
                        )
                        CommandRunnerCard(
                            commandInput = uiState.commandInput,
                            onCommandInputChange = onCommandInputChange,
                            onSubmitCommand = {
                                focusManager.clearFocus()
                                onSubmitCommand()
                            },
                            onOpenVoiceOverlay = onOpenVoiceOverlay,
                        )
                        SecurityBoundaryNoteCard()
                    }
                }
            } else {
                LiveTaskPanel(
                    taskState = uiState.liveTaskState,
                    onPause = onPauseTask,
                    onResume = onResumeTask,
                    onStop = onStopTask,
                    pendingApprovalPrompt = uiState.pendingTaskApprovalPrompt,
                    onApproveStep = onApproveTaskStep,
                    onRejectStep = onRejectTaskStep,
                )

                UniversalSystemVoiceControlCard(
                    uiState = uiState,
                    isBackgroundVoiceRunning = isBackgroundVoiceRunning,
                    onToggleBackgroundService = onToggleBackgroundService,
                    onTogglePersistentVoicePill = onTogglePersistentVoicePill,
                    onToggleShowMarkers = onToggleShowMarkers,
                    onExecuteQuickCommand = onExecuteQuickCommand,
                )

                OverlayGuidanceCard(
                    uiState = uiState,
                    onToggleOverlayEnabled = onToggleOverlayEnabled,
                    onToggleShowMarkers = onToggleShowMarkers,
                )

                AccessibilityEngineCard(
                    isAccessibilityEnabled = isAccessibilityEnabled,
                    activePkg = activePkg,
                    snapshotElementsCount = snapshot.elements.size,
                    snapshotSummaryLines = snapshot.summaryLines(limit = 5),
                    screenshotsCount = uiState.screenshots.size,
                    onOpenPermissions = onOpenPermissions,
                    onOpenScreenshotSetup = onOpenScreenshotSetup,
                )

                CommandRunnerCard(
                    commandInput = uiState.commandInput,
                    onCommandInputChange = onCommandInputChange,
                    onSubmitCommand = {
                        focusManager.clearFocus()
                        onSubmitCommand()
                    },
                    onOpenVoiceOverlay = onOpenVoiceOverlay,
                )

                SecurityBoundaryNoteCard()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UniversalSystemVoiceControlCard(
    uiState: MainUiState,
    isBackgroundVoiceRunning: Boolean,
    onToggleBackgroundService: () -> Unit,
    onTogglePersistentVoicePill: (Boolean) -> Unit,
    onToggleShowMarkers: (Boolean) -> Unit,
    onExecuteQuickCommand: (String) -> Unit,
) {
    SaraGlassCard(borderColor = SaraViolet.copy(alpha = 0.65f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Devices,
                contentDescription = null,
                tint = SaraViolet,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Android System Voice Control",
                    style = MaterialTheme.typography.titleSmall,
                    color = SaraCyan,
                )
                Text(
                    text = uiState.deviceCapabilities.badgeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = SaraEmerald,
                    modifier = Modifier.testTag("live_device_profile_badge"),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Phone, Tablet, Foldable ya TV par har app aur setting ko sirf bolkar control karein — typing, scroll, notifications, media aur numbered taps ke saath.",
            style = MaterialTheme.typography.bodySmall,
            color = SaraTextSecondary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.Mic, contentDescription = null, tint = SaraCyan, modifier = Modifier.size(18.dp))
                Text(
                    text = "Background Always-On Voice",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Switch(
                checked = isBackgroundVoiceRunning,
                onCheckedChange = { onToggleBackgroundService() },
                modifier = Modifier.testTag("live_background_voice_switch"),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Floating Voice HUD Pill Across Apps",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = uiState.overlayState.showPersistentVoicePill,
                onCheckedChange = onTogglePersistentVoicePill,
                modifier = Modifier.testTag("live_persistent_pill_switch"),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Grid & Numbered Markers ([1..36])",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = uiState.overlayState.showNumberedMarkers,
                onCheckedChange = onToggleShowMarkers,
                modifier = Modifier.testTag("live_system_markers_switch"),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "One-Tap System Voice Actions:",
            style = MaterialTheme.typography.labelMedium,
            color = SaraCyan,
        )
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            systemVoiceShortcuts.forEach { shortcut ->
                AssistChip(
                    onClick = { onExecuteQuickCommand(shortcut.command) },
                    label = { Text(shortcut.label, style = MaterialTheme.typography.labelSmall) },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = SaraSurfaceElevated,
                        labelColor = SaraCyan,
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag(shortcut.tag),
                )
            }
        }
    }
}

@Composable
private fun OverlayGuidanceCard(
    uiState: MainUiState,
    onToggleOverlayEnabled: (Boolean) -> Unit,
    onToggleShowMarkers: (Boolean) -> Unit,
) {
    SaraGlassCard(borderColor = SaraCyan.copy(alpha = 0.6f)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.CenterFocusStrong,
                contentDescription = null,
                tint = SaraCyan,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "SARA Overlay • Screen Markers & Guidance",
                    style = MaterialTheme.typography.titleSmall,
                    color = SaraCyan,
                )
                Text(
                    text = "Screen par [1][2][3] markers aur highlight nishaan dikhte hain taaki aap bina screen chhuye sirf bolkar device chala sakein.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SaraTextSecondary,
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Visual Target Highlight & Step HUD",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = uiState.overlayState.isOverlayEnabled,
                onCheckedChange = onToggleOverlayEnabled,
                modifier = Modifier.testTag("live_overlay_enabled_switch"),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Numbered Screen Markers ([1] [2] [3]...)",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = uiState.overlayState.showNumberedMarkers,
                onCheckedChange = onToggleShowMarkers,
                modifier = Modifier.testTag("live_overlay_markers_switch"),
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Voice Commands: \"Number dikhao\" • \"2 dabao\" • \"Type hello\" • \"Clear text\" • \"Double tap\" • \"Long press\" • \"Scroll top/bottom\"",
            style = MaterialTheme.typography.labelSmall,
            color = SaraEmerald,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccessibilityEngineCard(
    isAccessibilityEnabled: Boolean,
    activePkg: String,
    snapshotElementsCount: Int,
    snapshotSummaryLines: List<String>,
    screenshotsCount: Int,
    onOpenPermissions: () -> Unit,
    onOpenScreenshotSetup: () -> Unit,
) {
    SaraGlassCard(borderColor = if (isAccessibilityEnabled) SaraEmerald else SaraAmber.copy(alpha = 0.6f)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.AccessibilityNew,
                contentDescription = null,
                tint = if (isAccessibilityEnabled) SaraEmerald else SaraAmber,
                modifier = Modifier.size(26.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isAccessibilityEnabled) {
                        "Accessibility Node Engine: Active"
                    } else {
                        "Accessibility Node Engine: Disabled"
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = if (isAccessibilityEnabled) {
                        "Foreground: ${activePkg.ifBlank { "Listening for window..." }} • Verified cross-app multi-window tap, scroll, voice typing & UI reading ready."
                    } else {
                        "Enable SARA Accessibility Service in Permissions Dashboard for cross-app UI tapping, numbered markers, scrolling, and verified multi-step automation."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = SaraTextSecondary,
                )
            }
        }
        if (isAccessibilityEnabled && snapshotElementsCount > 0) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Observed UI Nodes ($snapshotElementsCount):",
                style = MaterialTheme.typography.labelMedium,
                color = SaraCyan,
            )
            snapshotSummaryLines.forEach { line ->
                Text(
                    text = "• $line",
                    style = MaterialTheme.typography.labelSmall,
                    color = SaraTextMuted,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onOpenPermissions,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("live_open_permissions_btn"),
            ) {
                Icon(Icons.Filled.Security, contentDescription = null)
                Spacer(modifier = Modifier.padding(3.dp))
                Text("Permissions Dashboard")
            }
            OutlinedButton(
                onClick = onOpenScreenshotSetup,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("live_open_screenshot_btn"),
            ) {
                Icon(Icons.Filled.Screenshot, contentDescription = null)
                Spacer(modifier = Modifier.padding(3.dp))
                Text("Screen Capture ($screenshotsCount)")
            }
        }
    }
}

@Composable
private fun CommandRunnerCard(
    commandInput: String,
    onCommandInputChange: (String) -> Unit,
    onSubmitCommand: () -> Unit,
    onOpenVoiceOverlay: () -> Unit,
) {
    SaraGlassCard {
        Text(
            text = "Run Verified Command or Launch Voice Mode",
            style = MaterialTheme.typography.titleSmall,
        )
        Spacer(modifier = Modifier.height(8.dp))
        SaraOutlinedTextField(
            value = commandInput,
            onValueChange = onCommandInputChange,
            label = { Text("Instruction (Hindi / Hinglish / English)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            onKeyboardAction = { onSubmitCommand() },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_control_command_input"),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onSubmitCommand,
                colors = ButtonDefaults.buttonColors(containerColor = SaraViolet),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("live_control_execute_btn"),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White)
                Spacer(modifier = Modifier.padding(2.dp))
                Text("Run Task", color = Color.White)
            }
            OutlinedButton(
                onClick = onOpenVoiceOverlay,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("live_control_voice_btn"),
            ) {
                Text("Voice Mode")
            }
        }
    }
}

@Composable
private fun SecurityBoundaryNoteCard() {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = SaraSurfaceElevated,
        border = BorderStroke(1.dp, SaraAmber.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "Android Security Boundary: Accessibility Service, MediaProjection (per-session screen capture), aur FLAG_SECURE / Banking / Lockscreen PIN restrictions ke kaaran protected dialogs par OS consent zaroori rehta hai. SARA sirf user-approved actions hi karti hai.",
            style = MaterialTheme.typography.labelSmall,
            color = SaraTextSecondary,
            modifier = Modifier.padding(12.dp),
        )
    }
}
