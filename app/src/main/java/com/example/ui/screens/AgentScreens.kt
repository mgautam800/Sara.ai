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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.example.core.model.AgentId
import com.example.core.model.AgentSpec
import com.example.ui.components.SaraGlassCard
import com.example.ui.components.agentIconFor
import com.example.ui.state.MainUiState
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraEmerald
import com.example.ui.theme.SaraOutline
import com.example.ui.theme.SaraSurfaceElevated
import com.example.ui.theme.SaraTextSecondary
import com.example.ui.theme.SaraViolet

@Composable
fun AgentDashboardScreen(
    uiState: MainUiState,
    onSelectAgent: (AgentId) -> Unit,
    onBack: () -> Unit = {},
) {
    BackHandler(onBack = onBack)

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("agents_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back_button),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.agents_title),
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.agents_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SaraTextSecondary,
                        )
                    }
                }
            }

            items(uiState.agents, key = { it.id.name }) { agent ->
                val isFocused = uiState.activeAgent.id == agent.id
                SaraGlassCard(
                    onClick = { onSelectAgent(agent.id) },
                    elevated = isFocused,
                    borderColor = if (isFocused) SaraCyan else SaraOutline,
                    modifier = Modifier.testTag("agent_card_${agent.id.name.lowercase()}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = SaraViolet.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, SaraViolet.copy(alpha = 0.5f)),
                            ) {
                                Icon(
                                    imageVector = agentIconFor(agent.id),
                                    contentDescription = null,
                                    tint = SaraCyan,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .size(24.dp),
                                )
                            }

                            Column {
                                Text(
                                    text = agent.title,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = agent.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SaraTextSecondary,
                                )
                            }
                        }

                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = SaraSurfaceElevated,
                            border = BorderStroke(1.dp, SaraOutline),
                        ) {
                            Text(
                                text = agent.targetPhase,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isFocused) SaraCyan else SaraViolet,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AgentDetailScreen(
    agent: AgentSpec,
    isActiveFocus: Boolean,
    onSetActiveFocus: () -> Unit,
    onBack: () -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("agent_detail_back"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back_button),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = agent.title,
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            text = "${agent.targetPhase} • ${agent.status.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = SaraCyan,
                        )
                    }
                }
            }

            item {
                SaraGlassCard(elevated = true) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = agentIconFor(agent.id),
                            contentDescription = null,
                            tint = SaraCyan,
                            modifier = Modifier.size(32.dp),
                        )
                        Text(
                            text = agent.subtitle,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = onSetActiveFocus,
                        enabled = !isActiveFocus,
                        colors = ButtonDefaults.buttonColors(containerColor = SaraViolet),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("set_active_agent_button"),
                    ) {
                        Text(
                            text = if (isActiveFocus) "Focused on Core Deck" else "Set as Core Deck Focus",
                            color = Color.White,
                        )
                    }
                }
            }

            item {
                SaraGlassCard {
                    Text(
                        text = stringResource(R.string.agent_responsibilities_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = SaraCyan,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    agent.responsibilities.forEach { item ->
                        Row(
                            modifier = Modifier.padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = SaraEmerald,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = item,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }

            item {
                SaraGlassCard(borderColor = SaraEmerald.copy(alpha = 0.5f)) {
                    Text(
                        text = stringResource(R.string.agent_boundaries_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = SaraEmerald,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    agent.securityBoundaries.forEach { boundary ->
                        Row(
                            modifier = Modifier.padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Security,
                                contentDescription = null,
                                tint = SaraEmerald,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = boundary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = SaraTextSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}
