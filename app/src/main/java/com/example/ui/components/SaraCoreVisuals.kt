package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.AgentId
import com.example.core.model.AssistantState
import com.example.ui.theme.SaraBlue
import com.example.ui.theme.SaraCrimson
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraOutline
import com.example.ui.theme.SaraSurface
import com.example.ui.theme.SaraSurfaceElevated
import com.example.ui.theme.SaraViolet
import com.example.ui.theme.SaraVioletBright
import kotlin.math.PI
import kotlin.math.sin

fun agentIconFor(agentId: AgentId): ImageVector = when (agentId) {
    AgentId.PHONE_CONTROL -> Icons.Filled.PhoneAndroid
    AgentId.WEB_RESEARCH -> Icons.Filled.TravelExplore
    AgentId.SOCIAL_MEDIA -> Icons.Filled.Public
    AgentId.BUSINESS_MANAGER -> Icons.Filled.Storefront
    AgentId.SECURITY -> Icons.Filled.Shield
    AgentId.DEVELOPER -> Icons.Filled.Code
    AgentId.VISION -> Icons.Filled.CenterFocusStrong
    AgentId.FINANCE -> Icons.Filled.AccountBalanceWallet
    AgentId.PERSONAL_ASSISTANT -> Icons.AutoMirrored.Filled.EventNote
}

@Composable
fun SaraGlassCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    borderColor: Color = SaraOutline,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    val surfaceColor = if (elevated) SaraSurfaceElevated else SaraSurface
    val cardModifier = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick)
    } else {
        modifier.fillMaxWidth()
    }

    Surface(
        modifier = cardModifier,
        shape = shape,
        color = surfaceColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = if (elevated) 4.dp else 1.dp,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun SaraAnimatedCore(
    state: AssistantState,
    onCoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    coreSize: Dp = 196.dp,
) {
    val transition = rememberInfiniteTransition(label = "sara_core_transition")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    AssistantState.THINKING -> 2600
                    AssistantState.LISTENING, AssistantState.SPEAKING -> 4200
                    AssistantState.STANDBY -> 9000
                    AssistantState.STOPPED -> 20000
                },
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sara_core_rotation",
    )
    val pulse by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    AssistantState.LISTENING, AssistantState.SPEAKING -> 900
                    AssistantState.THINKING -> 1100
                    else -> 2200
                },
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "sara_core_pulse",
    )

    val primaryAccent = when (state) {
        AssistantState.STOPPED -> SaraCrimson
        AssistantState.LISTENING -> SaraCyan
        AssistantState.THINKING -> SaraVioletBright
        AssistantState.SPEAKING -> SaraEmerald
        AssistantState.STANDBY -> SaraViolet
    }
    val secondaryAccent = when (state) {
        AssistantState.STOPPED -> SaraCrimson.copy(alpha = 0.45f)
        AssistantState.SPEAKING -> SaraCyan
        else -> SaraBlue
    }
    val coreDescription = stringResource(R.string.cd_sara_animated_core)

    Box(
        modifier = modifier
            .size(coreSize)
            .semantics { contentDescription = coreDescription }
            .clip(MaterialTheme.shapes.extraLarge)
            .minimumInteractiveComponentSize()
            .clickable(onClick = onCoreClick)
            .testTag("core_mic_button"),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = size.minDimension
            val center = Offset(size.width / 2f, size.height / 2f)
            val effectivePulse = if (state == AssistantState.STOPPED) 0.92f else pulse

            // Outer radial glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryAccent.copy(alpha = 0.28f),
                        secondaryAccent.copy(alpha = 0.10f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = (minDim / 2f) * effectivePulse,
                ),
                radius = (minDim / 2f) * effectivePulse,
                center = center,
            )

            // Outer dashed orbital ring
            val outerRadius = minDim * 0.41f
            rotate(degrees = if (state == AssistantState.STOPPED) 0f else rotation, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(primaryAccent, secondaryAccent, Color.Transparent, primaryAccent),
                    ),
                    startAngle = 0f,
                    sweepAngle = 255f,
                    useCenter = false,
                    topLeft = Offset(center.x - outerRadius, center.y - outerRadius),
                    size = Size(outerRadius * 2f, outerRadius * 2f),
                    style = Stroke(width = minDim * 0.022f, cap = StrokeCap.Round),
                )
            }

            // Counter-rotating inner telemetry ring
            val innerRadius = minDim * 0.32f
            rotate(degrees = if (state == AssistantState.STOPPED) 0f else -rotation * 1.4f, pivot = center) {
                drawArc(
                    color = secondaryAccent.copy(alpha = 0.78f),
                    startAngle = 35f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(center.x - innerRadius, center.y - innerRadius),
                    size = Size(innerRadius * 2f, innerRadius * 2f),
                    style = Stroke(width = minDim * 0.015f, cap = StrokeCap.Round),
                )
                drawArc(
                    color = primaryAccent.copy(alpha = 0.78f),
                    startAngle = 215f,
                    sweepAngle = 120f,
                    useCenter = false,
                    topLeft = Offset(center.x - innerRadius, center.y - innerRadius),
                    size = Size(innerRadius * 2f, innerRadius * 2f),
                    style = Stroke(width = minDim * 0.015f, cap = StrokeCap.Round),
                )
            }

            // Central orb fill
            val coreOrbRadius = minDim * 0.21f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryAccent.copy(alpha = 0.42f),
                        SaraSurfaceElevated,
                    ),
                    center = center,
                    radius = coreOrbRadius,
                ),
                radius = coreOrbRadius,
                center = center,
            )
            drawCircle(
                color = primaryAccent.copy(alpha = 0.85f),
                radius = coreOrbRadius,
                center = center,
                style = Stroke(width = minDim * 0.012f),
            )
        }

        Icon(
            imageVector = if (state == AssistantState.STOPPED) Icons.Filled.MicOff else Icons.Filled.Mic,
            contentDescription = null,
            tint = if (state == AssistantState.STOPPED) SaraCrimson else Color.White,
            modifier = Modifier.size(34.dp),
        )
    }
}

@Composable
fun SaraAudioWaveform(
    state: AssistantState,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "sara_waveform")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sara_wave_phase",
    )

    val barColor = when (state) {
        AssistantState.STOPPED -> SaraCrimson.copy(alpha = 0.5f)
        AssistantState.LISTENING -> SaraCyan
        AssistantState.SPEAKING -> SaraEmerald
        AssistantState.THINKING -> SaraVioletBright
        AssistantState.STANDBY -> SaraViolet.copy(alpha = 0.65f)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp),
    ) {
        val barCount = 28
        val totalWidth = size.width
        val slotWidth = totalWidth / barCount
        val barWidth = (slotWidth * 0.48f).coerceAtLeast(3f)
        val centerY = size.height / 2f

        for (i in 0 until barCount) {
            val amplitude = when (state) {
                AssistantState.STOPPED -> 0.08f
                AssistantState.STANDBY -> 0.16f + 0.12f * ((sin(phase + i * 0.45f) + 1f) / 2f)
                AssistantState.THINKING -> 0.25f + 0.45f * ((sin(phase * 1.4f + i * 0.55f) + 1f) / 2f)
                AssistantState.LISTENING, AssistantState.SPEAKING ->
                    0.22f + 0.72f * ((sin(phase * 1.8f + i * 0.65f) + 1f) / 2f)
            }
            val barHeight = (size.height * amplitude).coerceAtLeast(4f)
            val x = i * slotWidth + (slotWidth - barWidth) / 2f
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, centerY - barHeight / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}
