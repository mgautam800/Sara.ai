package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.model.AgentSpec
import com.example.core.model.EffectiveRunMode
import com.example.data.local.ConversationEntity
import com.example.data.local.MessageRole
import com.example.services.BackgroundServiceState
import com.example.services.ServiceHealthSnapshot
import com.example.ui.theme.SaraAmber
import com.example.ui.theme.SaraCrimson
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraOutline
import com.example.ui.theme.SaraSurface
import com.example.ui.theme.SaraSurfaceElevated
import com.example.ui.theme.SaraTextMuted
import com.example.ui.theme.SaraTextSecondary
import com.example.ui.theme.SaraViolet

data class UiChatMessage(
    val id: Long,
    val role: MessageRole,
    val text: String,
    val agentId: com.example.core.model.AgentId,
    val runMode: EffectiveRunMode,
    val attachmentUri: String? = null,
    val screenshotUri: String? = null,
    val suggestedWebSearchQuery: String? = null,
    val isError: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatMessageBubble(
    message: UiChatMessage,
    agentSpec: AgentSpec?,
    isLatestSaraResponse: Boolean,
    isSpeakingThisMessage: Boolean,
    onToggleSpeakMessage: (UiChatMessage) -> Unit,
    onOpenScreenshotViewer: () -> Unit,
    onSaveSnippetToMemory: (String) -> Unit,
    onSearchOnGoogle: (String) -> Unit = {},
    onAnalyzeScreenshot: (String) -> Unit = {},
    onOpenAccessibilitySettings: () -> Unit = {},
) {
    val isUser = message.role == MessageRole.USER
    val clipboardManager = LocalClipboardManager.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = if (isUser) SaraViolet.copy(alpha = 0.25f) else SaraSurfaceElevated,
            border = BorderStroke(
                1.dp,
                when {
                    message.isError -> SaraCrimson.copy(alpha = 0.65f)
                    isUser -> SaraViolet.copy(alpha = 0.60f)
                    else -> SaraOutline
                },
            ),
            modifier = Modifier.widthIn(max = 580.dp),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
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
                            imageVector = if (isUser) agentIconFor(message.agentId) else Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = if (isUser) SaraCyan else SaraCyan,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (isUser) "You" else "SARA • ${agentSpec?.title ?: "Assistant"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isUser) SaraCyan else SaraEmerald,
                        )
                    }
                    if (!isUser) {
                        Text(
                            text = message.runMode.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = SaraTextMuted,
                        )
                    }
                }

                if (!message.attachmentUri.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    AsyncImage(
                        model = message.attachmentUri,
                        contentDescription = "Attached photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .clip(MaterialTheme.shapes.small),
                    )
                }

                if (!message.screenshotUri.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = SaraSurface,
                        border = BorderStroke(1.dp, SaraCyan.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .clickable(onClick = onOpenScreenshotViewer)
                            .testTag("chat_screenshot_preview"),
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            AsyncImage(
                                model = message.screenshotUri,
                                contentDescription = "Captured screenshot preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp)
                                    .clip(MaterialTheme.shapes.small),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Screenshot,
                                    contentDescription = null,
                                    tint = SaraCyan,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Saved in Pictures/SARA • Tap to open Gallery",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SaraCyan,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                val textModifier = if (isLatestSaraResponse) {
                    Modifier.testTag("live_response_text")
                } else {
                    Modifier
                }
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = textModifier,
                )

                if (!isUser) {
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        IconButton(
                            onClick = { onToggleSpeakMessage(message) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("speak_msg_${message.id}"),
                        ) {
                            Icon(
                                imageVector = if (isSpeakingThisMessage) Icons.Filled.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = if (isSpeakingThisMessage) "Stop playback" else "Play voice response",
                                tint = if (isSpeakingThisMessage) SaraAmber else SaraCyan,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        IconButton(
                            onClick = { clipboardManager.setText(AnnotatedString(message.text)) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = "Copy response",
                                tint = SaraTextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        if (!message.isError && message.text.length > 8) {
                            IconButton(
                                onClick = { onSaveSnippetToMemory(message.text) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BookmarkAdd,
                                    contentDescription = "Save to Personal Memory",
                                    tint = SaraTextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        if (!message.screenshotUri.isNullOrBlank()) {
                            AssistChip(
                                onClick = { onAnalyzeScreenshot(message.screenshotUri) },
                                label = { Text("Ask SARA") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = SaraCyan,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = SaraSurface,
                                    labelColor = SaraCyan,
                                ),
                                border = BorderStroke(1.dp, SaraCyan.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("bubble_analyze_screenshot_chip"),
                            )
                        }

                        if (message.text.contains("Accessibility", ignoreCase = true) &&
                            (message.text.contains("disabled", ignoreCase = true) ||
                                message.text.contains("enable", ignoreCase = true))
                        ) {
                            AssistChip(
                                onClick = onOpenAccessibilitySettings,
                                label = { Text("Enable Accessibility") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.AccessibilityNew,
                                        contentDescription = null,
                                        tint = SaraAmber,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = SaraSurface,
                                    labelColor = SaraAmber,
                                ),
                                border = BorderStroke(1.dp, SaraAmber.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("enable_accessibility_chip"),
                            )
                        }

                        if (!message.suggestedWebSearchQuery.isNullOrBlank()) {
                            AssistChip(
                                onClick = { onSearchOnGoogle(message.suggestedWebSearchQuery) },
                                label = { Text("Search Google") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Search,
                                        contentDescription = null,
                                        tint = SaraCyan,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = SaraSurface,
                                    labelColor = SaraCyan,
                                ),
                                border = BorderStroke(1.dp, SaraCyan.copy(alpha = 0.5f)),
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BackgroundServiceStatusCard(
    serviceHealth: ServiceHealthSnapshot,
    onStartService: () -> Unit,
    onPauseService: () -> Unit,
    onResumeService: () -> Unit,
    onStopService: () -> Unit,
) {
    val statusColor = when (serviceHealth.serviceState) {
        BackgroundServiceState.RUNNING_LISTENING -> SaraEmerald
        BackgroundServiceState.PAUSED, BackgroundServiceState.STARTING -> SaraAmber
        BackgroundServiceState.ERROR -> SaraCrimson
        BackgroundServiceState.STOPPED -> SaraTextMuted
    }

    SaraGlassCard(borderColor = statusColor.copy(alpha = 0.55f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Filled.SettingsInputAntenna,
                    contentDescription = null,
                    tint = statusColor,
                )
                Column {
                    Text(
                        text = "Background Voice Service: ${serviceHealth.serviceState.label}",
                        style = MaterialTheme.typography.titleSmall,
                        color = statusColor,
                        modifier = Modifier.testTag("service_status_label"),
                    )
                    Text(
                        text = serviceHealth.lastError ?: "Android 15 microphone FGS with persistent notification",
                        style = MaterialTheme.typography.bodySmall,
                        color = SaraTextSecondary,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (serviceHealth.serviceState) {
                BackgroundServiceState.STOPPED, BackgroundServiceState.ERROR -> {
                    Button(
                        onClick = onStartService,
                        colors = ButtonDefaults.buttonColors(containerColor = SaraViolet),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("service_start_btn"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.padding(2.dp))
                        Text("Start Service", color = Color.White)
                    }
                }
                BackgroundServiceState.RUNNING_LISTENING, BackgroundServiceState.STARTING -> {
                    OutlinedButton(
                        onClick = onPauseService,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("service_pause_btn"),
                    ) {
                        Icon(Icons.Filled.Pause, contentDescription = null)
                        Spacer(modifier = Modifier.padding(2.dp))
                        Text("Pause")
                    }
                    OutlinedButton(
                        onClick = onStopService,
                        border = BorderStroke(1.dp, SaraCrimson),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = SaraCrimson),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("service_stop_btn"),
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = null)
                        Spacer(modifier = Modifier.padding(2.dp))
                        Text("Stop")
                    }
                }
                BackgroundServiceState.PAUSED -> {
                    Button(
                        onClick = onResumeService,
                        colors = ButtonDefaults.buttonColors(containerColor = SaraEmerald),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("service_resume_btn"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.Black)
                        Spacer(modifier = Modifier.padding(2.dp))
                        Text("Resume", color = Color.Black)
                    }
                    OutlinedButton(
                        onClick = onStopService,
                        border = BorderStroke(1.dp, SaraCrimson),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = SaraCrimson),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("service_stop_btn"),
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = null)
                        Spacer(modifier = Modifier.padding(2.dp))
                        Text("Stop")
                    }
                }
            }
        }
    }
}

@Composable
fun ConversationHistoryDialog(
    conversations: List<ConversationEntity>,
    activeConversationId: Long?,
    onSelectConversation: (Long) -> Unit,
    onDeleteConversation: (Long) -> Unit,
    onNewConversation: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Conversation History") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        onNewConversation()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SaraViolet),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text("+ New Conversation", color = Color.White)
                }

                if (conversations.isEmpty()) {
                    Text(
                        text = "No saved conversations yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SaraTextSecondary,
                    )
                } else {
                    conversations.take(8).forEach { conv ->
                        val isSelected = conv.id == activeConversationId
                        Surface(
                            onClick = {
                                onSelectConversation(conv.id)
                                onDismiss()
                            },
                            shape = MaterialTheme.shapes.small,
                            color = if (isSelected) SaraViolet.copy(alpha = 0.22f) else SaraSurfaceElevated,
                            border = BorderStroke(1.dp, if (isSelected) SaraCyan else SaraOutline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = conv.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { onDeleteConversation(conv.id) },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Delete conversation",
                                        tint = SaraCrimson,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}
