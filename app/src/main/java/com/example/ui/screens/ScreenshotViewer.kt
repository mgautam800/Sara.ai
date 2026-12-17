package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.capture.CapturedScreenshot
import com.example.ui.components.SaraGlassCard
import com.example.ui.theme.SaraCrimson
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraOutline
import com.example.ui.theme.SaraTextSecondary
import com.example.ui.theme.SaraViolet
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScreenshotViewer(
    screenshots: List<CapturedScreenshot>,
    onCaptureNew: () -> Unit,
    onDelete: (CapturedScreenshot) -> Unit,
    onBack: () -> Unit,
    onAnalyzeWithSara: (CapturedScreenshot) -> Unit = {},
) {
    BackHandler(onBack = onBack)

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("screenshot_viewer_back"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back_button),
                            )
                        }
                        Column {
                            Text(
                                text = "Pictures/SARA Gallery",
                                style = MaterialTheme.typography.headlineSmall,
                            )
                            Text(
                                text = "${screenshots.size} captured screenshots",
                                style = MaterialTheme.typography.labelMedium,
                                color = SaraCyan,
                            )
                        }
                    }

                    Button(
                        onClick = onCaptureNew,
                        colors = ButtonDefaults.buttonColors(containerColor = SaraViolet),
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Filled.Screenshot, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.padding(3.dp))
                        Text("Capture", color = Color.White)
                    }
                }
            }

            if (screenshots.isEmpty()) {
                item {
                    SaraGlassCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhotoLibrary,
                                contentDescription = null,
                                tint = SaraCyan,
                            )
                            Text(
                                text = "No screenshots saved in Pictures/SARA yet.",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Say \"SARA screenshot lo\" or tap Capture above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SaraTextSecondary,
                            )
                        }
                    }
                }
            } else {
                items(screenshots, key = { it.uri.toString() }) { shot ->
                    val dateStr = SimpleDateFormat("dd MMM, HH:mm", Locale.US)
                        .format(Date(shot.timestampMs))
                    SaraGlassCard(borderColor = SaraOutline) {
                        AsyncImage(
                            model = shot.uri,
                            contentDescription = "Captured screenshot ${shot.displayName}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clip(MaterialTheme.shapes.small),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = shot.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "$dateStr • ${shot.width}x${shot.height}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SaraTextSecondary,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = { onAnalyzeWithSara(shot) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SaraCyan,
                                        contentColor = Color.Black,
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("analyze_screenshot_btn"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = Color.Black,
                                    )
                                    Spacer(modifier = Modifier.padding(3.dp))
                                    Text("Ask SARA", color = Color.Black)
                                }
                                IconButton(
                                    onClick = { onDelete(shot) },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Delete screenshot",
                                        tint = SaraCrimson,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
