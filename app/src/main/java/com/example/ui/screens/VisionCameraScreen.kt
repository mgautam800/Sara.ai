package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.components.SaraGlassCard
import com.example.ui.components.SaraOutlinedTextField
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VisionCameraScreen(
    uiState: MainUiState,
    onBindPreview: (LifecycleOwner, PreviewView, Boolean) -> Unit,
    onSwitchCamera: () -> Unit,
    onToggleTorch: () -> Unit,
    onToggleBackgroundCamera: (Boolean) -> Unit,
    onAskQuestion: (String) -> Unit,
    onVoiceAsk: () -> Unit,
    onSpeakAnswer: () -> Unit,
    onStopAndClose: () -> Unit,
    onBack: () -> Unit,
    onPreviewDisposed: () -> Unit = {},
) {
    BackHandler(onBack = onBack)

    val lifecycleOwner = LocalLifecycleOwner.current
    val focusManager = LocalFocusManager.current
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var questionInput by remember { mutableStateOf("") }

    LaunchedEffect(previewViewRef, uiState.isFrontCamera) {
        val pv = previewViewRef ?: return@LaunchedEffect
        onBindPreview(lifecycleOwner, pv, uiState.isFrontCamera)
    }

    DisposableEffect(Unit) {
        onDispose {
            onPreviewDisposed()
        }
    }

    val quickPrompts = remember {
        listOf(
            "Mere saamne kya hai?" to "Mere saamne camera mein kya dikhai de raha hai? Sab detail mein batao.",
            "Mobile / Product Info" to "Camera mein jo mobile ya product dikh raha hai uski detail, brand/model (agar clear ho), aur features batao.",
            "Text Padho (OCR)" to "Yahan jo bhi text ya document likha hai usse padh kar saaf saaf batao.",
            "Translate Text" to "Yahan jo text likha hai usse Hinglish aur Hindi mein translate karo.",
            "Damage Check" to "Kya saamne dikhne wale device ya object mein koi damage ya fault dikh raha hai? Detail mein check karo.",
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SaraBlack)
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Top Privacy & Camera Controls Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vision_back_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back from Camera Vision",
                            tint = SaraCyan,
                        )
                    }

                    Surface(
                        color = if (uiState.isCameraActive) SaraEmerald.copy(alpha = 0.16f) else SaraAmber.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(
                            1.dp,
                            if (uiState.isCameraActive) SaraEmerald else SaraAmber,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (uiState.isCameraActive) SaraEmerald else SaraAmber),
                            )
                            Text(
                                text = buildString {
                                    append(if (uiState.isFrontCamera) "FRONT CAM" else "BACK CAM")
                                    if (uiState.isBackgroundCameraActive) append(" • BG ON")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onSwitchCamera,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vision_switch_lens_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Cameraswitch,
                            contentDescription = "Switch Front or Back Camera",
                            tint = SaraCyan,
                        )
                    }
                    if (!uiState.isFrontCamera) {
                        IconButton(
                            onClick = onToggleTorch,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("vision_torch_btn"),
                        ) {
                            Icon(
                                imageVector = if (uiState.isTorchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                                contentDescription = "Toggle Camera Torch",
                                tint = if (uiState.isTorchEnabled) SaraAmber else SaraTextSecondary,
                            )
                        }
                    }
                    IconButton(
                        onClick = onStopAndClose,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vision_stop_close_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Stop Camera and Close",
                            tint = SaraCrimson,
                        )
                    }
                }
            }

            // Live CameraX Viewfinder
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.45f)
                    .heightIn(min = 210.dp),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(
                    1.5.dp,
                    if (uiState.isCameraActive) SaraCyan.copy(alpha = 0.7f) else SaraAmber.copy(alpha = 0.7f),
                ),
                color = Color.Black,
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                previewViewRef = this
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("vision_camera_preview"),
                    )

                    Surface(
                        color = SaraBlack.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp),
                    ) {
                        Text(
                            text = uiState.visionTelemetrySummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = SaraCyan,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // Background Camera Toggle + Error Notice
            SaraGlassCard(borderColor = if (uiState.isBackgroundCameraActive) SaraEmerald else SaraOutline) {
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
                        Icon(
                            imageVector = Icons.Filled.Videocam,
                            contentDescription = null,
                            tint = if (uiState.isBackgroundCameraActive) SaraEmerald else SaraCyan,
                        )
                        Column {
                            Text(
                                text = "Background AI Camera Service",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "Allow karte hi camera privacy notification ke saath background mein active rahega.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SaraTextSecondary,
                            )
                        }
                    }
                    Switch(
                        checked = uiState.isBackgroundCameraActive,
                        onCheckedChange = onToggleBackgroundCamera,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vision_background_switch"),
                    )
                }

                uiState.visionCameraError?.let { err ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = SaraCrimson,
                    )
                }
            }

            // Quick Visual Q&A Chips
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                quickPrompts.forEach { (label, prompt) ->
                    AssistChip(
                        onClick = { onAskQuestion(prompt) },
                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = SaraSurfaceElevated,
                            labelColor = SaraCyan,
                        ),
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    )
                }
            }

            // AI Vision Answer Box (Scrollable + Voice Replay)
            val answerDisplay = when {
                uiState.isAnalyzingVision && uiState.visionStreamingText.isNotBlank() -> uiState.visionStreamingText
                uiState.visionAnswerText.isNotBlank() -> uiState.visionAnswerText
                else -> "Camera active hai. Neeche mic ya button se poochein: 'Mere saamne kya hai?' ya 'Is mobile ki jaankari do.'"
            }

            SaraGlassCard(
                borderColor = if (uiState.isAnalyzingVision) SaraViolet else SaraCyan.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.35f),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (uiState.isAnalyzingVision) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = SaraCyan,
                            )
                        }
                        Text(
                            text = if (uiState.isAnalyzingVision) "SARA Camera Analyze Kar Rahi Hai..." else "SARA Vision Jawab",
                            style = MaterialTheme.typography.labelLarge,
                            color = SaraCyan,
                        )
                    }

                    IconButton(
                        onClick = onSpeakAnswer,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vision_speak_btn"),
                    ) {
                        Icon(
                            imageVector = if (uiState.voiceStatus.isSpeaking) Icons.Filled.Stop else Icons.Filled.VolumeUp,
                            contentDescription = "Speak Vision Answer",
                            tint = if (uiState.voiceStatus.isSpeaking) SaraCrimson else SaraEmerald,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = answerDisplay,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                    )
                }
            }

            // Bottom Visual Q&A Input Bar + Mic
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SaraOutlinedTextField(
                    value = questionInput,
                    onValueChange = { questionInput = it },
                    placeholder = { Text("Camera ke baare mein poochein...") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    onKeyboardAction = {
                        focusManager.clearFocus()
                        val q = questionInput.trim()
                        if (q.isNotEmpty()) {
                            questionInput = ""
                            onAskQuestion(q)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("vision_question_input"),
                )

                FilledIconButton(
                    onClick = onVoiceAsk,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (uiState.voiceStatus.isListening) SaraCrimson else SaraSurfaceElevated,
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("vision_mic_btn"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Mic,
                        contentDescription = "Ask Camera Question by Voice",
                        tint = Color.White,
                    )
                }

                FilledIconButton(
                    onClick = {
                        focusManager.clearFocus()
                        val q = questionInput.trim().ifBlank { "Mere saamne kya dikhai de raha hai?" }
                        questionInput = ""
                        onAskQuestion(q)
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = SaraCyan),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("vision_send_btn"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Analyze Camera Frame",
                        tint = Color.Black,
                    )
                }
            }
        }
    }
}
