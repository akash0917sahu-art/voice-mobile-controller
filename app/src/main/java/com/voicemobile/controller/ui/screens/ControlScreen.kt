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
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.voicemobile.controller.domain.model.CommandLogEntry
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
    logs: List<CommandLogEntry>,
    onMicClick: () -> Unit,
    onContinuousToggle: (Boolean) -> Unit,
    onRequestMic: () -> Unit,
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
        "scroll down",
        "volume badhao",
        "torch on",
        "torch off",
        "Wi-Fi settings kholo",
        "take screenshot",
        "back jao",
        "home jao"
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
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onOpenOverlaySettings = onOpenOverlaySettings,
                onOpenBatterySettings = onOpenBatterySettings
            )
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
                    Text(
                        text = "Manual Command Tester",
                        style = MaterialTheme.typography.titleMedium
                    )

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
                            label = { Text("Type English, Hinglish, or Hindi command") },
                            placeholder = { Text("e.g. YouTube kholo") },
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
                                imageVector = Icons.Rounded.Send,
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
