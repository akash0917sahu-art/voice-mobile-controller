package com.voicemobile.controller.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddTask
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.voicemobile.controller.data.UserSettings
import com.voicemobile.controller.domain.model.CommandAlias
import com.voicemobile.controller.domain.model.TaskRepeatRule
import com.voicemobile.controller.domain.parser.JarvisTask
import com.voicemobile.controller.ui.components.GlassCard
import com.voicemobile.controller.ui.components.SciFiStatusBadge
import com.voicemobile.controller.ui.theme.JarvisIndigo
import com.voicemobile.controller.ui.theme.JarvisTheme
import com.voicemobile.controller.ui.theme.StatusGreen
import com.voicemobile.controller.ui.theme.StatusRed

@Composable
fun MemoryScreen(
    settings: UserSettings,
    tasks: List<JarvisTask>,
    aliases: List<CommandAlias>,
    logsCount: Int,
    onBack: () -> Unit,
    onSaveProfile: (String, String) -> Unit,
    onAddTask: (String, String, TaskRepeatRule) -> Unit,
    onToggleTask: (String) -> Unit,
    onRemoveTask: (String) -> Unit,
    onRemoveAlias: (String) -> Unit,
    onSaveHistoryToggle: (Boolean) -> Unit,
    onExportMemory: () -> Unit,
    onClearAllMemory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val jarvisColors = JarvisTheme.colors
    var nameDraft by remember(settings.userName) { mutableStateOf(settings.userName) }
    var cityDraft by remember(settings.defaultCity) { mutableStateOf(settings.defaultCity) }

    var taskTitleDraft by rememberSaveable { mutableStateOf("") }
    var taskDueDraft by rememberSaveable { mutableStateOf("") }
    var taskRepeatDraft by remember { mutableStateOf(TaskRepeatRule.NONE) }
    var showRepeatMenu by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            GlassCard(glowAccent = jarvisColors.cyanGlow, contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = jarvisColors.cyanGlow
                            )
                        }
                        Column {
                            Text(
                                text = "Personal Memory & Tasks",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Preferences, Tasks, Repeating Reminders & Privacy",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    SciFiStatusBadge(
                        label = "${tasks.count { !it.completed }} OPEN",
                        dotColor = jarvisColors.cyanGlow
                    )
                }
            }
        }

        // Personal Profile Card
        item {
            GlassCard(glowAccent = jarvisColors.electricAccent) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Person, contentDescription = null, tint = jarvisColors.cyanGlow)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "User Preferences",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { nameDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        label = { Text("Preferred Name / Salutation (e.g. Sir, Akash)") }
                    )
                    OutlinedTextField(
                        value = cityDraft,
                        onValueChange = { cityDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        label = { Text("Default City for Weather (optional)") }
                    )
                    Button(
                        onClick = { onSaveProfile(nameDraft, cityDraft) },
                        colors = ButtonDefaults.buttonColors(containerColor = jarvisColors.electricAccent)
                    ) {
                        Text("Save Preferences")
                    }
                }
            }
        }

        // Tasks & Repeating Reminders Card
        item {
            GlassCard(glowAccent = StatusGreen) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AddTask, contentDescription = null, tint = StatusGreen)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Saved Tasks & Repeating Reminders",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedTextField(
                        value = taskTitleDraft,
                        onValueChange = { taskTitleDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        label = { Text("Task title (e.g. Call client, Take medicine)") }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = taskDueDraft,
                            onValueChange = { taskDueDraft = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            label = { Text("Time / Note") }
                        )
                        OutlinedButton(onClick = { showRepeatMenu = true }) {
                            Text(taskRepeatDraft.label)
                        }
                        DropdownMenu(
                            expanded = showRepeatMenu,
                            onDismissRequest = { showRepeatMenu = false }
                        ) {
                            TaskRepeatRule.entries.forEach { rule ->
                                DropdownMenuItem(
                                    text = { Text(rule.label) },
                                    onClick = {
                                        taskRepeatDraft = rule
                                        showRepeatMenu = false
                                    }
                                )
                            }
                        }
                    }
                    Button(
                        onClick = {
                            onAddTask(taskTitleDraft, taskDueDraft, taskRepeatDraft)
                            taskTitleDraft = ""
                            taskDueDraft = ""
                            taskRepeatDraft = TaskRepeatRule.NONE
                        },
                        enabled = taskTitleDraft.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = StatusGreen)
                    ) {
                        Text("Add Task / Reminder")
                    }

                    if (tasks.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            tasks.forEach { task ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = task.completed,
                                        onCheckedChange = { onToggleTask(task.id) }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = task.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None
                                            ),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        val meta = listOfNotNull(
                                            task.repeatRule.takeIf { it != TaskRepeatRule.NONE }?.label,
                                            task.dueNote.takeIf { it.isNotBlank() }
                                        ).joinToString(" • ")
                                        if (meta.isNotBlank()) {
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = jarvisColors.cyanGlow
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onRemoveTask(task.id) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = "Delete task",
                                            tint = StatusRed,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Say \"Task add karo buy milk\" or \"Daily exercise ka repeating reminder lagao\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Learned Shortcuts Summary Card
        item {
            GlassCard(glowAccent = JarvisIndigo) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Custom Voice Shortcuts (${aliases.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (aliases.isEmpty()) {
                        Text(
                            text = "No custom shortcuts saved yet. Teach JARVIS in Settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        aliases.forEach { alias ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "\"${alias.phrase}\" → ${alias.target.displayLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { onRemoveAlias(alias.id) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Delete shortcut",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Privacy, Export & Wipe Memory Card
        item {
            GlassCard(glowAccent = StatusRed) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PrivacyTip, contentDescription = null, tint = jarvisColors.cyanGlow)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Privacy, History & Export",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Save Command History Locally", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Passwords, OTPs & API keys are never stored. Currently $logsCount entries in session.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.saveHistoryEnabled,
                            onCheckedChange = onSaveHistoryToggle
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onExportMemory,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Export Safe JSON")
                        }
                        OutlinedButton(
                            onClick = onClearAllMemory,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Clear All")
                        }
                    }
                }
            }
        }
    }
}
