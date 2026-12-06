package com.voicemobile.controller.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.voicemobile.controller.domain.model.CommandLogEntry
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.PendingActionKind
import com.voicemobile.controller.domain.model.PipelineTrace
import com.voicemobile.controller.executor.DeviceCallState
import com.voicemobile.controller.ui.PermissionStatus
import com.voicemobile.controller.ui.components.CommandLogSection
import com.voicemobile.controller.ui.components.MicControlCard
import com.voicemobile.controller.ui.components.PermissionStatusSection
import com.voicemobile.controller.voice.ListenerState

@Composable
fun ControlScreen(
    permissions: PermissionStatus,
    listenerState: ListenerState,
    continuousEnabled: Boolean,
    rmsDb: Float,
    partialTranscript: String,
    lastParsedSummary: String?,
    listenerError: String?,
    conversationState: ConversationState,
    detectedLanguage: LanguageStyle,
    lastTrace: PipelineTrace?,
    callState: DeviceCallState,
    logs: List<CommandLogEntry>,
    onMicClick: () -> Unit,
    onContinuousToggle: (Boolean) -> Unit,
    onRequestMic: () -> Unit,
    onRequestContactsAndCall: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onSubmitTextCommand: (String) -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    var testInput by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    val quickSamples = listOf(
        "Battery kitni hai?",
        "Tum kya kar sakte ho?",
        "Mujhe weather batao",
        "What's the time?",
        "YouTube pe lofi search karo",
        "WhatsApp kholo",
        "scroll down",
        "volume badhao",
        "torch on"
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            PermissionStatusSection(
                status = permissions,
                onRequestMic = onRequestMic,
                onRequestContactsAndCall = onRequestContactsAndCall,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onOpenOverlaySettings = onOpenOverlaySettings,
                onOpenBatterySettings = onOpenBatterySettings
            )
        }

        if (conversationState !is ConversationState.Idle ||
            callState == DeviceCallState.OFFHOOK ||
            callState == DeviceCallState.RINGING
        ) {
            item {
                ActiveContextCard(
                    conversationState = conversationState,
                    detectedLanguage = detectedLanguage,
                    callState = callState,
                    onSelectChoice = { idx -> onSubmitTextCommand("${idx + 1}") },
                    onConfirm = { onSubmitTextCommand("yes") },
                    onCancel = { onSubmitTextCommand("cancel") }
                )
            }
        }

        item {
            MicControlCard(
                listenerState = listenerState,
                continuousEnabled = continuousEnabled,
                hasMicPermission = permissions.hasMicPermission,
                rmsDb = rmsDb,
                partialTranscript = partialTranscript,
                lastParsedSummary = lastParsedSummary,
                errorMessage = listenerError,
                onMicClick = onMicClick,
                onContinuousToggle = onContinuousToggle
            )
        }

        if (lastTrace != null) {
            item {
                PipelineTraceBanner(trace = lastTrace)
            }
        }

        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Natural Language Command Tester",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Detected: ${detectedLanguage.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = testInput,
                            onValueChange = { testInput = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("Speak or type naturally in HI / EN / Hinglish") },
                            placeholder = { Text("e.g. Suraj bhai ko text kar do") },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (testInput.isNotBlank()) {
                                        onSubmitTextCommand(testInput)
                                        testInput = ""
                                        focusManager.clearFocus()
                                    }
                                }
                            )
                        )
                        FilledIconButton(
                            onClick = {
                                if (testInput.isNotBlank()) {
                                    onSubmitTextCommand(testInput)
                                    testInput = ""
                                    focusManager.clearFocus()
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Run command"
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickSamples.forEach { sample ->
                            AssistChip(
                                onClick = { onSubmitTextCommand(sample) },
                                label = { Text(sample) }
                            )
                        }
                    }
                }
            }
        }

        item {
            CommandLogSection(
                logs = logs,
                onClearLogs = onClearLogs
            )
        }
    }
}

@Composable
private fun PipelineTraceBanner(trace: PipelineTrace) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "AI Brain Pipeline • ${trace.entities.source}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            val entityParts = buildList {
                add("intent=${trace.entities.intentName}")
                trace.entities.application?.let { add("app=$it") }
                trace.entities.contactName?.let { add("contact=$it") }
                trace.entities.searchQuery?.let { add("query=$it") }
                trace.entities.messageContent?.let { add("msg=\"$it\"") }
            }.joinToString(" • ")
            Text(
                text = entityParts,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Response: ${trace.result.spokenFeedback}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun ActiveContextCard(
    conversationState: ConversationState,
    detectedLanguage: LanguageStyle,
    callState: DeviceCallState,
    onSelectChoice: (Int) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "JARVIS Context Memory (${detectedLanguage.name})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            when (conversationState) {
                is ConversationState.AwaitingRecipient -> {
                    val label = if (conversationState.actionKind == PendingActionKind.WHATSAPP_MESSAGE) {
                        "WhatsApp message"
                    } else {
                        "phone call"
                    }
                    Text(
                        text = "Waiting for recipient contact name for $label.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedButton(onClick = onCancel) { Text("Cancel") }
                }
                is ConversationState.AwaitingContactChoice -> {
                    Text(
                        text = "Multiple contacts matched. Select one:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        conversationState.options.forEachIndexed { index, contact ->
                            FilledTonalButton(
                                onClick = { onSelectChoice(index) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${index + 1}. ${contact.displayName} (${contact.phoneNumber})")
                            }
                        }
                    }
                    OutlinedButton(onClick = onCancel) { Text("Cancel") }
                }
                is ConversationState.AwaitingMessageBody -> {
                    Text(
                        text = "Recipient: ${conversationState.contactName} — waiting for your message text.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedButton(onClick = onCancel) { Text("Cancel") }
                }
                is ConversationState.AwaitingSendConfirmation -> {
                    Text(
                        text = "Ready for ${conversationState.contactName}: \"${conversationState.messageText}\"",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onConfirm) { Text("Confirm & Open WhatsApp") }
                        OutlinedButton(onClick = onCancel) { Text("Cancel") }
                    }
                }
                is ConversationState.AwaitingCallConfirmation -> {
                    Text(
                        text = "Ready to call ${conversationState.contactName} (${conversationState.phoneNumber}). Confirm?",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onConfirm) { Text("Place Call") }
                        OutlinedButton(onClick = onCancel) { Text("Cancel") }
                    }
                }
                is ConversationState.AwaitingSearchQuery -> {
                    Text(
                        text = "Waiting for search query${conversationState.appQuery?.let { " in $it" } ?: ""}.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedButton(onClick = onCancel) { Text("Cancel") }
                }
                ConversationState.Idle -> Unit
            }

            if (callState == DeviceCallState.OFFHOOK || callState == DeviceCallState.RINGING) {
                Text(
                    text = "Phone Call State: ${callState.name} (reported by TelephonyManager)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
