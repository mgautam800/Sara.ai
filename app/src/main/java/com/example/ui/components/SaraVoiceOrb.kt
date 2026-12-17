package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.AssistantState
import com.example.ui.theme.SaraBlue
import com.example.ui.theme.SaraCrimson
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraSurfaceElevated
import com.example.ui.theme.SaraViolet
import com.example.ui.theme.SaraVioletBright
import kotlin.math.PI
import kotlin.math.sin

enum class OrbState(val label: String) {
    IDLE("READY"),
    LISTENING("LISTENING..."),
    THINKING("THINKING..."),
    SPEAKING("SPEAKING..."),
    ERROR("ERROR"),
}

fun AssistantState.toOrbState(hasError: Boolean = false): OrbState = when {
    this == AssistantState.STOPPED || hasError -> OrbState.ERROR
    this == AssistantState.LISTENING -> OrbState.LISTENING
    this == AssistantState.THINKING -> OrbState.THINKING
    this == AssistantState.SPEAKING -> OrbState.SPEAKING
    else -> OrbState.IDLE
}

@Composable
fun SaraVoiceOrb(
    orbState: OrbState,
    audioLevel: Float,
    onOrbClick: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 180.dp,
) {
    val transition = rememberInfiniteTransition(label = "sara_voice_orb_transition")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    OrbState.THINKING -> 2200
                    OrbState.LISTENING, OrbState.SPEAKING -> 3800
                    OrbState.IDLE -> 8500
                    OrbState.ERROR -> 16000
                },
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orb_rotation",
    )

    val pulse by transition.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    OrbState.LISTENING -> 750
                    OrbState.SPEAKING -> 850
                    OrbState.THINKING -> 1050
                    else -> 2100
                },
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orb_pulse",
    )

    val primaryColor = when (orbState) {
        OrbState.ERROR -> SaraCrimson
        OrbState.LISTENING -> SaraCyan
        OrbState.THINKING -> SaraVioletBright
        OrbState.SPEAKING -> SaraEmerald
        OrbState.IDLE -> SaraViolet
    }
    val secondaryColor = when (orbState) {
        OrbState.ERROR -> SaraCrimson.copy(alpha = 0.5f)
        OrbState.SPEAKING -> SaraCyan
        else -> SaraBlue
    }

    val cdText = stringResource(R.string.cd_sara_animated_core)
    val dynamicBoost = 1f + (audioLevel.coerceIn(0f, 1f) * 0.14f)

    Box(
        modifier = modifier
            .size(orbSize)
            .semantics { contentDescription = cdText }
            .clip(MaterialTheme.shapes.extraLarge)
            .minimumInteractiveComponentSize()
            .clickable(onClick = onOrbClick)
            .testTag("core_mic_button"),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = size.minDimension
            val center = Offset(size.width / 2f, size.height / 2f)
            val scaleFactor = if (orbState == OrbState.ERROR) 0.94f else pulse * dynamicBoost

            // Ambient radial halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.34f),
                        secondaryColor.copy(alpha = 0.14f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = (minDim / 2f) * scaleFactor.coerceAtMost(1.12f),
                ),
                radius = (minDim / 2f) * scaleFactor.coerceAtMost(1.12f),
                center = center,
            )

            // Outer energy ring
            val outerR = minDim * 0.41f
            rotate(degrees = if (orbState == OrbState.ERROR) 0f else rotation, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(primaryColor, secondaryColor, Color.Transparent, primaryColor),
                    ),
                    startAngle = 0f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = Offset(center.x - outerR, center.y - outerR),
                    size = Size(outerR * 2f, outerR * 2f),
                    style = Stroke(width = minDim * 0.025f, cap = StrokeCap.Round),
                )
            }

            // Counter-rotating dual telemetry arcs
            val innerR = minDim * 0.32f
            rotate(degrees = if (orbState == OrbState.ERROR) 0f else -rotation * 1.45f, pivot = center) {
                drawArc(
                    color = secondaryColor.copy(alpha = 0.85f),
                    startAngle = 20f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(center.x - innerR, center.y - innerR),
                    size = Size(innerR * 2f, innerR * 2f),
                    style = Stroke(width = minDim * 0.017f, cap = StrokeCap.Round),
                )
                drawArc(
                    color = primaryColor.copy(alpha = 0.85f),
                    startAngle = 200f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(center.x - innerR, center.y - innerR),
                    size = Size(innerR * 2f, innerR * 2f),
                    style = Stroke(width = minDim * 0.017f, cap = StrokeCap.Round),
                )
            }

            // Core glowing sphere
            val sphereR = minDim * 0.22f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.50f),
                        SaraSurfaceElevated,
                    ),
                    center = center,
                    radius = sphereR,
                ),
                radius = sphereR,
                center = center,
            )
            drawCircle(
                color = primaryColor.copy(alpha = 0.9f),
                radius = sphereR,
                center = center,
                style = Stroke(width = minDim * 0.014f),
            )
        }

        Icon(
            imageVector = when (orbState) {
                OrbState.ERROR -> Icons.Filled.MicOff
                OrbState.THINKING -> Icons.Filled.Psychology
                OrbState.SPEAKING -> Icons.Filled.GraphicEq
                OrbState.LISTENING, OrbState.IDLE -> Icons.Filled.Mic
            },
            contentDescription = null,
            tint = if (orbState == OrbState.ERROR) SaraCrimson else Color.White,
            modifier = Modifier.size(34.dp),
        )
    }
}

@Composable
fun LiveListeningWaveform(
    orbState: OrbState,
    audioLevel: Float,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "live_waveform")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "waveform_phase",
    )

    val barColor = when (orbState) {
        OrbState.ERROR -> SaraCrimson.copy(alpha = 0.6f)
        OrbState.LISTENING -> SaraCyan
        OrbState.SPEAKING -> SaraEmerald
        OrbState.THINKING -> SaraVioletBright
        OrbState.IDLE -> SaraViolet.copy(alpha = 0.65f)
    }

    val liveBoost = audioLevel.coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp),
    ) {
        val barCount = 30
        val slotWidth = size.width / barCount
        val barWidth = (slotWidth * 0.48f).coerceAtLeast(3f)
        val centerY = size.height / 2f

        for (i in 0 until barCount) {
            val wave = (sin(phase * 1.7f + i * 0.58f) + 1f) / 2f
            val amplitude = when (orbState) {
                OrbState.ERROR -> 0.10f
                OrbState.IDLE -> 0.15f + 0.12f * wave
                OrbState.THINKING -> 0.25f + 0.48f * wave
                OrbState.LISTENING -> (0.20f + 0.45f * wave + 0.35f * liveBoost).coerceAtMost(0.98f)
                OrbState.SPEAKING -> 0.25f + 0.65f * wave
            }
            val barH = (size.height * amplitude).coerceAtLeast(4f)
            val x = i * slotWidth + (slotWidth - barWidth) / 2f
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, centerY - barH / 2f),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}
