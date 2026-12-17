package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.core.model.AssistantState
import com.example.services.BackgroundServiceState
import com.example.ui.state.MainUiState
import com.example.ui.theme.SaraAmber
import com.example.ui.theme.SaraBlack
import com.example.ui.theme.SaraCrimson
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraOutline
import com.example.ui.theme.SaraSurfaceElevated
import com.example.ui.theme.SaraTextSecondary
import com.example.ui.theme.SaraViolet

@Composable
fun GeminiLiveOverlay(
    uiState: MainUiState,
    onToggleListen: () -> Unit,
    onToggleContinuousLoop: (Boolean) -> Unit,
    onToggleBackgroundService: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val orbState = uiState.assistantState.toOrbState(hasError = uiState.lastCommandError)
    val isSvcRunning = uiState.serviceHealth.serviceState == BackgroundServiceState.RUNNING_LISTENING
    val glowColor = when (orbState) {
        OrbState.LISTENING -> SaraCyan
        OrbState.SPEAKING -> SaraEmerald
        OrbState.THINKING -> SaraViolet
        OrbState.ERROR -> SaraCrimson
        OrbState.IDLE -> SaraCyan.copy(alpha = 0.7f)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        SaraBlack,
                        SaraBlack,
                        glowColor.copy(alpha = 0.22f),
                    ),
                ),
            )
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        val compactHeight = maxHeight < 620.dp
        val adaptiveOrbSize = if (compactHeight) 144.dp else 210.dp

        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top Live Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = SaraSurfaceElevated,
                    border = BorderStroke(1.dp, glowColor.copy(alpha = 0.6f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AllInclusive,
                            contentDescription = null,
                            tint = glowColor,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "SARA Live • ${uiState.effectiveRunMode.badge}",
                            style = MaterialTheme.typography.labelMedium,
                            color = glowColor,
                        )
                    }
                }

                if (uiState.voiceProfileEnrolled) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = SaraSurfaceElevated,
                        border = BorderStroke(1.dp, SaraEmerald.copy(alpha = 0.5f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = SaraEmerald,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "Voice ID Ready",
                                style = MaterialTheme.typography.labelSmall,
                                color = SaraEmerald,
                            )
                        }
                    }
                }
            }

            // Center Orb + Spoken Feedback
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = when (uiState.assistantState) {
                        AssistantState.LISTENING -> "Main sun rahi hoon..."
                        AssistantState.THINKING -> "Kaam ho raha hai..."
                        AssistantState.SPEAKING -> "SARA bol rahi hai..."
                        AssistantState.STOPPED -> "Paused"
                        AssistantState.STANDBY -> "Tap Mic ya 'Hey SARA' bolein"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = glowColor,
                )

                SaraVoiceOrb(
                    orbState = orbState,
                    audioLevel = uiState.audioLevel,
                    onOrbClick = onToggleListen,
                    orbSize = adaptiveOrbSize,
                )

                LiveListeningWaveform(
                    orbState = orbState,
                    audioLevel = uiState.audioLevel,
                )

                val displayLine = when {
                    uiState.voiceStatus.isListening && uiState.voiceStatus.partialTranscript.isNotBlank() ->
                        "\"${uiState.voiceStatus.partialTranscript}\""
                    uiState.liveResponseText.isNotBlank() ->
                        uiState.liveResponseText
                    else ->
                        "Notes, coding, research, screenshots, APK download/uninstall, aur mobile settings bolkar chalayein."
                }
                Text(
                    text = displayLine,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 5,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }

            // Bottom Live Controls: Continuous Loop + Always-On BG + Mic / Close
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = SaraSurfaceElevated,
                    border = BorderStroke(1.dp, SaraOutline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Continuous Hands-Free Loop",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    text = "Auto-listen again after SARA finishes speaking",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SaraTextSecondary,
                                )
                            }
                            Switch(
                                checked = uiState.continuousHandsFreeMode,
                                onCheckedChange = onToggleContinuousLoop,
                                modifier = Modifier.testTag("live_continuous_switch"),
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Background Always-Ready Service",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    text = if (isSvcRunning) "Active with persistent notification" else "Tap switch to run when minimized",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSvcRunning) SaraEmerald else SaraTextSecondary,
                                )
                            }
                            Switch(
                                checked = isSvcRunning,
                                onCheckedChange = { onToggleBackgroundService() },
                                modifier = Modifier.testTag("live_background_switch"),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledIconButton(
                        onClick = onToggleListen,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = when {
                                uiState.voiceStatus.isListening -> SaraCyan
                                uiState.voiceStatus.isSpeaking || uiState.assistantState == AssistantState.THINKING -> SaraAmber
                                else -> SaraViolet
                            },
                            contentColor = if (uiState.voiceStatus.isListening) Color.Black else Color.White,
                        ),
                        shape = CircleShape,
                        modifier = Modifier
                            .size(64.dp)
                            .testTag("live_mic_toggle_btn"),
                    ) {
                        Icon(
                            imageVector = when {
                                uiState.voiceStatus.isListening -> Icons.Filled.Pause
                                uiState.voiceStatus.isSpeaking || uiState.assistantState == AssistantState.THINKING -> Icons.Filled.Stop
                                else -> Icons.Filled.Mic
                            },
                            contentDescription = "Toggle Live Microphone",
                            modifier = Modifier.size(30.dp),
                        )
                    }

                    FilledIconButton(
                        onClick = onClose,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = SaraCrimson,
                            contentColor = Color.White,
                        ),
                        shape = CircleShape,
                        modifier = Modifier
                            .size(64.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("live_close_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Exit Live Mode",
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }
        }
    }
}
