package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.MemoryCategory
import com.example.data.local.MemoryEntity
import com.example.ui.components.SaraGlassCard
import com.example.ui.components.SaraOutlinedTextField
import com.example.ui.theme.SaraCrimson
import com.example.ui.theme.SaraCyan
import com.example.ui.theme.SaraOutline
import com.example.ui.theme.SaraTextMuted
import com.example.ui.theme.SaraTextSecondary
import com.example.ui.theme.SaraViolet

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoryScreen(
    memories: List<MemoryEntity>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSaveNewMemory: (MemoryCategory, String, String) -> Unit,
    onUpdateMemory: (MemoryEntity, String, String, MemoryCategory) -> Unit,
    onDeleteMemory: (MemoryEntity) -> Unit,
    onClearAllMemories: () -> Unit,
    onExportMemories: () -> Unit,
    voiceProfileEnrolled: Boolean = false,
    isVaultUnlocked: Boolean = false,
    onVerifyVaultPassphrase: (String) -> Boolean = { true },
    onLockVault: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    var showAddOrEditDialog by remember { mutableStateOf(false) }
    var editingMemory by remember { mutableStateOf<MemoryEntity?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var pendingProtectedAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var passphraseAttempt by remember { mutableStateOf("") }
    var passphraseError by remember { mutableStateOf(false) }

    fun runWithVoicePassphraseIfNeeded(action: () -> Unit) {
        if (!voiceProfileEnrolled || isVaultUnlocked) {
            action()
        } else {
            passphraseAttempt = ""
            passphraseError = false
            pendingProtectedAction = action
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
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
                        .testTag("memory_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Personal Memory Vault",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = "${memories.size} approved records • Only saved with your consent",
                        style = MaterialTheme.typography.labelMedium,
                        color = SaraCyan,
                    )
                }
                Button(
                    onClick = {
                        editingMemory = null
                        showAddOrEditDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SaraViolet),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("add_memory_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.padding(3.dp))
                    Text("Add", color = Color.White)
                }
            }

            SaraOutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Search preferences, tasks, notes, business...") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("memory_search_field"),
            )

            if (voiceProfileEnrolled) {
                SaraGlassCard(borderColor = if (isVaultUnlocked) SaraCyan.copy(alpha = 0.5f) else SaraViolet.copy(alpha = 0.6f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = if (isVaultUnlocked) Icons.Filled.LockOpen else Icons.Filled.Lock,
                                contentDescription = null,
                                tint = SaraCyan,
                            )
                            Column {
                                Text(
                                    text = if (isVaultUnlocked) "Voice Passphrase Vault: Unlocked" else "Voice Passphrase Guard Active",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = if (isVaultUnlocked) {
                                        "Export & Clear All unlocked for this session."
                                    } else {
                                        "Export & Clear All require your enrolled passphrase."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SaraTextSecondary,
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                if (isVaultUnlocked) {
                                    onLockVault()
                                } else {
                                    runWithVoicePassphraseIfNeeded {}
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("vault_lock_toggle_btn"),
                        ) {
                            Text(if (isVaultUnlocked) "Lock" else "Unlock")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { runWithVoicePassphraseIfNeeded { onExportMemories() } },
                    enabled = memories.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_memory_button"),
                ) {
                    Icon(Icons.Filled.IosShare, contentDescription = null)
                    Spacer(modifier = Modifier.padding(3.dp))
                    Text("Export JSON")
                }

                OutlinedButton(
                    onClick = { runWithVoicePassphraseIfNeeded { showClearConfirm = true } },
                    enabled = memories.isNotEmpty(),
                    border = BorderStroke(1.dp, SaraCrimson.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SaraCrimson),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("clear_memory_button"),
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null)
                    Spacer(modifier = Modifier.padding(3.dp))
                    Text("Clear All")
                }
            }

            if (memories.isEmpty()) {
                SaraGlassCard(borderColor = SaraOutline) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Psychology,
                            contentDescription = null,
                            tint = SaraCyan,
                        )
                        Text(
                            text = "No personal memories saved yet",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Tap 'Add' above or approve saving a fact from chat. SARA never stores sensitive memories without your approval.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SaraTextSecondary,
                        )
                    }
                }
            } else {
                memories.forEach { item ->
                    SaraGlassCard(borderColor = SaraOutline) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SaraCyan,
                                )
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            Row {
                                IconButton(
                                    onClick = {
                                        editingMemory = item
                                        showAddOrEditDialog = true
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = "Edit memory",
                                        tint = SaraCyan,
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteMemory(item) },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Delete memory",
                                        tint = SaraCrimson,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = item.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SaraTextSecondary,
                        )
                    }
                }
            }
        }
    }

    if (showAddOrEditDialog) {
        val currentEdit = editingMemory
        var title by remember(currentEdit) { mutableStateOf(currentEdit?.title.orEmpty()) }
        var content by remember(currentEdit) { mutableStateOf(currentEdit?.content.orEmpty()) }
        var selectedCategory by remember(currentEdit) {
            mutableStateOf(
                currentEdit?.let { runCatching { MemoryCategory.valueOf(it.category) }.getOrNull() }
                    ?: MemoryCategory.NOTE,
            )
        }

        AlertDialog(
            onDismissRequest = { showAddOrEditDialog = false },
            title = { Text(if (currentEdit == null) "Save Approved Memory" else "Edit Memory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MemoryCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SaraViolet.copy(alpha = 0.28f),
                                ),
                            )
                        }
                    }
                    SaraOutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("memory_dialog_title"),
                    )
                    SaraOutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("Details") },
                        singleLine = false,
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth().testTag("memory_dialog_content"),
                    )
                    Text(
                        text = "Stored locally in Room database under your full control.",
                        style = MaterialTheme.typography.labelSmall,
                        color = SaraTextMuted,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (content.isNotBlank()) {
                            if (currentEdit == null) {
                                onSaveNewMemory(selectedCategory, title.ifBlank { selectedCategory.label }, content)
                            } else {
                                onUpdateMemory(currentEdit, title.ifBlank { selectedCategory.label }, content, selectedCategory)
                            }
                            showAddOrEditDialog = false
                        }
                    },
                    modifier = Modifier.testTag("memory_dialog_save"),
                ) {
                    Text("Approve & Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddOrEditDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear All Memories?") },
            text = { Text("This will permanently remove all saved preferences, tasks, notes, and summaries.") },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAllMemories()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SaraCrimson),
                ) {
                    Text("Clear All", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (pendingProtectedAction != null) {
        AlertDialog(
            onDismissRequest = { pendingProtectedAction = null },
            title = { Text("Verify Voice Passphrase") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter your enrolled SARA Voice Passphrase to unlock protected Vault actions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SaraTextSecondary,
                    )
                    SaraOutlinedTextField(
                        value = passphraseAttempt,
                        onValueChange = {
                            passphraseAttempt = it
                            passphraseError = false
                        },
                        label = { Text("Voice Passphrase") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_passphrase_verify_input"),
                    )
                    if (passphraseError) {
                        Text(
                            text = "Passphrase match nahi hua. Dobara try karein.",
                            style = MaterialTheme.typography.labelSmall,
                            color = SaraCrimson,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (onVerifyVaultPassphrase(passphraseAttempt)) {
                            val act = pendingProtectedAction
                            pendingProtectedAction = null
                            act?.invoke()
                        } else {
                            passphraseError = true
                        }
                    },
                    modifier = Modifier.testTag("vault_passphrase_verify_btn"),
                ) {
                    Text("Verify")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingProtectedAction = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}
