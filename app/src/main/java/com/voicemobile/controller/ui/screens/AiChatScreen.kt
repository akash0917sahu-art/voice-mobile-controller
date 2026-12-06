package com.voicemobile.controller.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.voicemobile.controller.domain.model.CommandLogEntry
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.PipelineTrace
import com.voicemobile.controller.executor.DeviceCallState
import com.voicemobile.controller.ui.PermissionStatus
import com.voicemobile.controller.ui.components.ActiveContextCard
import com.voicemobile.controller.ui.components.GlassCard
import com.voicemobile.controller.ui.components.JarvisVisualState
import com.voicemobile.controller.ui.components.LiveWaveformVisualizer
import com.voicemobile.controller.ui.components.PipelineTraceBanner
import com.voicemobile.controller.ui.components.SciFiStatusBadge
import com.voicemobile.controller.ui.components.resolveJarvisVisualState
import com.voicemobile.controller.ui.theme.JarvisElectricBlue
import com.voicemobile.controller.ui.theme.JarvisNeonCyan
import com.voicemobile.controller.ui.theme.JarvisTheme
import com.voicemobile.controller.ui.theme.StatusAmber
import com.voicemobile.controller.ui.theme.StatusGreen
import com.voicemobile.controller.ui.theme.StatusRed
import com.voicemobile.controller.voice.ListenerState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AiChatScreen(
    permissions: PermissionStatus,
    listenerState: ListenerState,
    isThinking: Boolean,
    isSpeaking: Boolean,
    rmsDb: Float,
    partialTranscript: String,
    listenerError: String?,
    conversationState: ConversationState,
    detectedLanguage: LanguageStyle,
    callState: DeviceCallState,
    lastPipelineTrace: PipelineTrace?,
    logs: List<CommandLogEntry>,
    onToggleListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onClearMemory: () -> Unit,
    onSubmitTextCommand: (String) -> Unit,
    onRetryLastCommand: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val jarvisColors = JarvisTheme.colors
    val visualState = resolveJarvisVisualState(
        listenerState = listenerState,
        isThinking = isThinking,
        isSpeaking = isSpeaking
    )
    var chatInput by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val chronologicalLogs = remember(logs) { logs.asReversed() }
    val listState = rememberLazyListState()
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    LaunchedEffect(chronologicalLogs.size) {
        if (chronologicalLogs.isNotEmpty()) {
            listState.animateScrollToItem(chronologicalLogs.lastIndex)
        }
    }

    val quickSamples = remember {
        listOf(
            "WhatsApp खोलकर भाई को Hi भेज दो",
            "Notifications padho",
            "Aaj ki tarikh kya hai?",
            "5 minute ka timer lagao",
            "Subah 7 baje ka alarm lagao",
            "Taj Mahal ka rasta dikhao",
            "Papa ko phone lagao",
            "बैटरी कितनी है?"
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Live Voice Waveform HUD Card
        GlassCard(
            glowAccent = when (visualState) {
                JarvisVisualState.LISTENING -> JarvisNeonCyan
                JarvisVisualState.SPEAKING -> StatusGreen
                JarvisVisualState.THINKING, JarvisVisualState.PROCESSING -> StatusAmber
                JarvisVisualState.IDLE -> jarvisColors.electricAccent
            },
            cornerRadius = 18.dp,
            contentPadding = PaddingValues(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledIconButton(
                        onClick = onToggleListening,
                        modifier = Modifier.size(46.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (visualState == JarvisVisualState.LISTENING) {
                                StatusRed
                            } else {
                                JarvisElectricBlue
                            },
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = if (visualState == JarvisVisualState.LISTENING) {
                                Icons.Rounded.Stop
                            } else {
                                Icons.Rounded.Mic
                            },
                            contentDescription = if (visualState == JarvisVisualState.LISTENING) {
                                "Stop listening"
                            } else {
                                "Start voice command"
                            }
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (visualState) {
                                JarvisVisualState.LISTENING -> "Live Voice Waveform"
                                JarvisVisualState.THINKING -> "Analyzing Intent..."
                                JarvisVisualState.PROCESSING -> "Executing Action..."
                                JarvisVisualState.SPEAKING -> "JARVIS Speaking..."
                                JarvisVisualState.IDLE -> if (permissions.hasMicPermission) {
                                    "Voice Command & AI Chat"
                                } else {
                                    "Tap Mic to Grant Permission"
                                }
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = if (partialTranscript.isNotBlank()) {
                                "\"$partialTranscript\""
                            } else {
                                "Supports Hindi, English & Hinglish naturally"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (partialTranscript.isNotBlank()) {
                                jarvisColors.cyanGlow
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    SciFiStatusBadge(
                        label = detectedLanguage.name,
                        dotColor = jarvisColors.cyanGlow
                    )
                    if (isSpeaking) {
                        IconButton(onClick = onStopSpeaking, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = "Interrupt speech",
                                tint = StatusRed
                            )
                        }
                    }
                    IconButton(onClick = onClearMemory, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear conversation memory",
                            tint = jarvisColors.electricAccent
                        )
                    }
                }

                LiveWaveformVisualizer(
                    visualState = visualState,
                    rmsDb = rmsDb
                )

                if (!listenerError.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = listenerError,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusRed,
                            modifier = Modifier.weight(1f)
                        )
                        AssistChip(
                            onClick = onRetryLastCommand,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Replay,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Retry") }
                        )
                    }
                }
            }
        }

        // Active Multi-Turn Context Card
        AnimatedVisibility(
            visible = conversationState !is ConversationState.Idle ||
                callState == DeviceCallState.OFFHOOK ||
                callState == DeviceCallState.RINGING,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            ActiveContextCard(
                conversationState = conversationState,
                detectedLanguage = detectedLanguage,
                callState = callState,
                onSelectChoice = { index -> onSubmitTextCommand("${index + 1}") },
                onConfirm = { onSubmitTextCommand("confirm") },
                onCancel = { onSubmitTextCommand("cancel") }
            )
        }

        // Conversational AI Thread
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            if (chronologicalLogs.isEmpty()) {
                item {
                    GlassCard(
                        glowAccent = jarvisColors.cyanGlow,
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Namaste Sir, I am J.A.R.V.I.S.",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = jarvisColors.cyanGlow
                            )
                            Text(
                                text = "Speak using the microphone or type below in Hindi, English, or Hinglish. Every action goes through Intent Detection, Context Memory, Permission Check, and Verification.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            } else {
                items(chronologicalLogs, key = { it.id }) { entry ->
                    ChatExchangeItem(
                        entry = entry,
                        timeText = timeFormatter.format(Date(entry.timestampMillis)),
                        onReplay = { onSubmitTextCommand(entry.rawTranscript) }
                    )
                }
            }

            if (lastPipelineTrace != null) {
                item(key = "latest_pipeline_trace") {
                    PipelineTraceBanner(trace = lastPipelineTrace)
                }
            }
        }

        // Multilingual Sample Chips + Message Input Dock
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickSamples.forEach { sample ->
                    AssistChip(
                        onClick = { onSubmitTextCommand(sample) },
                        label = { Text(sample, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = chatInput,
                    onValueChange = { chatInput = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("Ask JARVIS in Hindi / EN / Hinglish...") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (chatInput.isNotBlank()) {
                                onSubmitTextCommand(chatInput)
                                chatInput = ""
                                focusManager.clearFocus()
                            }
                        }
                    )
                )
                FilledIconButton(
                    onClick = {
                        if (chatInput.isNotBlank()) {
                            onSubmitTextCommand(chatInput)
                            chatInput = ""
                            focusManager.clearFocus()
                        }
                    },
                    modifier = Modifier.size(50.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = jarvisColors.electricAccent,
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send command to JARVIS"
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatExchangeItem(
    entry: CommandLogEntry,
    timeText: String,
    onReplay: () -> Unit
) {
    val jarvisColors = JarvisTheme.colors
    val statusColor = when {
        !entry.success -> StatusRed
        !entry.verified -> StatusAmber
        else -> StatusGreen
    }
    val statusIcon = when {
        !entry.success -> Icons.Rounded.ErrorOutline
        !entry.verified -> Icons.Rounded.Warning
        else -> Icons.Rounded.CheckCircle
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // User bubble (Right aligned)
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.CenterEnd
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 290.dp)
                    .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp))
                    .background(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                JarvisElectricBlue.copy(alpha = 0.88f),
                                jarvisColors.indigoAccent.copy(alpha = 0.85f)
                            )
                        )
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = entry.rawTranscript,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f)
                )
            }
        }

        // JARVIS AI bubble (Left aligned)
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.CenterStart
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp))
                    .background(jarvisColors.glassSurfaceElevated)
                    .border(
                        width = 1.dp,
                        color = statusColor.copy(alpha = 0.42f),
                        shape = RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = entry.parsedSummary,
                        style = MaterialTheme.typography.labelMedium,
                        color = jarvisColors.cyanGlow,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onReplay,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Replay,
                            contentDescription = "Replay command",
                            tint = jarvisColors.electricAccent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Text(
                    text = entry.resultMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (!entry.success) {
                    AssistChip(
                        onClick = onReplay,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Replay,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        label = { Text("Retry Command") }
                    )
                }
            }
        }
    }
}
