package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.capture.ScreenshotWorkflowState
import com.example.ui.components.SaraGlassCard
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraTextSecondary
import com.example.ui.theme.SaraViolet

@Composable
fun ScreenshotPermissionScreen(
    workflowState: ScreenshotWorkflowState,
    savedCount: Int,
    onRequestCapture: () -> Unit,
    onOpenViewer: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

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
                        .testTag("screenshot_perm_back"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back_button),
                    )
                }
                Column {
                    Text(
                        text = "Screen Capture & MediaProjection",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = "Android 14 / 15 Compliant Capture",
                        style = MaterialTheme.typography.labelMedium,
                        color = SaraCyan,
                    )
                }
            }

            SaraGlassCard(elevated = true) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Screenshot,
                        contentDescription = null,
                        tint = SaraCyan,
                    )
                    Column {
                        Text(
                            text = "How \"SARA screenshot lo\" Works",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "1. Android shows the system screen-capture consent prompt.\n" +
                                "2. SARA starts its foreground MediaProjection service.\n" +
                                "3. A single frame is captured and saved to Pictures/SARA.\n" +
                                "4. Projection stops immediately — Android 15 requires fresh consent per session.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SaraTextSecondary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onRequestCapture,
                    colors = ButtonDefaults.buttonColors(containerColor = SaraViolet),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("capture_screenshot_now_button"),
                ) {
                    Icon(Icons.Filled.Screenshot, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.padding(4.dp))
                    Text("Capture Screenshot Now", color = Color.White)
                }
            }

            SaraGlassCard(borderColor = SaraEmerald.copy(alpha = 0.5f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = SaraEmerald,
                    )
                    Text(
                        text = "Privacy & Protected Windows: SARA never captures screens secretly or reuses expired MediaProjection tokens. Banking/OTP screens marked FLAG_SECURE by Android cannot be captured.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SaraTextSecondary,
                    )
                }
            }

            if (workflowState is ScreenshotWorkflowState.Failed) {
                SaraGlassCard {
                    Text(
                        text = "Last Capture Status: ${workflowState.message}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SaraCyan,
                    )
                }
            }

            OutlinedButton(
                onClick = onOpenViewer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("open_screenshot_viewer_button"),
            ) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                Spacer(modifier = Modifier.padding(4.dp))
                Text("View Captured Screenshots ($savedCount)")
            }
        }
    }
}
