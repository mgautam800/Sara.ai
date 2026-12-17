package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.OrbState
import com.example.ui.components.SaraVoiceOrb
import com.example.ui.theme.SaraBlack
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraTextSecondary
import com.example.ui.theme.SaraViolet
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    onFinished: () -> Unit,
    autoAdvanceMillis: Long = 900L,
) {
    LaunchedEffect(autoAdvanceMillis) {
        if (autoAdvanceMillis > 0L) {
            delay(autoAdvanceMillis)
            onFinished()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(SaraBlack, SaraViolet.copy(alpha = 0.16f), SaraBlack),
                ),
            )
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SaraVoiceOrb(
                orbState = OrbState.THINKING,
                audioLevel = 0.35f,
                onOrbClick = onFinished,
                orbSize = 180.dp,
            )

            Text(
                text = "SARA ULTIMATE",
                style = MaterialTheme.typography.headlineLarge.merge(
                    TextStyle(
                        brush = Brush.horizontalGradient(
                            colors = listOf(SaraCyan, SaraViolet, SaraEmerald),
                        ),
                        fontWeight = FontWeight.Bold,
                    ),
                ),
                textAlign = TextAlign.Center,
            )

            Text(
                text = stringResource(R.string.skydive_edition_subtitle),
                style = MaterialTheme.typography.titleSmall,
                color = SaraCyan,
                textAlign = TextAlign.Center,
            )

            Text(
                text = "Initializing Neural Core, Room Vault & Safety Gates...",
                style = MaterialTheme.typography.bodySmall,
                color = SaraTextSecondary,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(10.dp))

            Button(
                onClick = onFinished,
                colors = ButtonDefaults.buttonColors(containerColor = SaraViolet),
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(48.dp)
                    .testTag("splash_continue_button"),
            ) {
                Text("Enter Core Deck", color = Color.White)
            }
        }
    }
}
