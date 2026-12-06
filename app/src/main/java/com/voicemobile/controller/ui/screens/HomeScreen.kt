package com.voicemobile.controller.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.voicemobile.controller.domain.model.CommandLogEntry
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.executor.DeviceCallState
import com.voicemobile.controller.ui.PermissionStatus
import com.voicemobile.controller.ui.components.ActiveContextCard
import com.voicemobile.controller.ui.components.GlassCard
import com.voicemobile.controller.ui.components.JarvisVoiceVisualizer
import com.voicemobile.controller.ui.components.PermissionStatusSection
import com.voicemobile.controller.ui.components.SciFiSectionHeader
import com.voicemobile.controller.ui.components.SciFiStatusBadge
import com.voicemobile.controller.ui.components.resolveJarvisVisualState
import com.voicemobile.controller.ui.theme.JarvisIndigo
import com.voicemobile.controller.ui.theme.JarvisNeonCyan
import com.voicemobile.controller.ui.theme.JarvisTheme
import com.voicemobile.controller.ui.theme.StatusAmber
import com.voicemobile.controller.ui.theme.StatusGreen
import com.voicemobile.controller.ui.theme.StatusRed
import com.voicemobile.controller.voice.ListenerState

private data class QuickActionSpec(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val command: String
)

@Composable
fun HomeScreen(
    permissions: PermissionStatus,
    listenerState: ListenerState,
    isThinking: Boolean,
    isSpeaking: Boolean,
    rmsDb: Float,
    partialTranscript: String,
    listenerError: String?,
    continuousEnabled: Boolean,
    conversationState: ConversationState,
    detectedLanguage: LanguageStyle,
    callState: DeviceCallState,
    latestLog: CommandLogEntry?,
    totalLogsCount: Int,
    onToggleListening: () -> Unit,
    onContinuousToggle: (Boolean) -> Unit,
    onRequestMic: () -> Unit,
    onRequestContactsAndCall: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onSubmitTextCommand: (String) -> Unit,
    onNavigateToChat: () -> Unit,
    onNavigateToHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val jarvisColors = JarvisTheme.colors
    val visualState = resolveJarvisVisualState(
        listenerState = listenerState,
        isThinking = isThinking,
        isSpeaking = isSpeaking
    )

    val quickActions = listOf(
        QuickActionSpec(
            title = "WhatsApp",
            subtitle = "WhatsApp kholo",
            icon = Icons.AutoMirrored.Rounded.Chat,
            accent = StatusGreen,
            command = "WhatsApp kholo"
        ),
        QuickActionSpec(
            title = "Message Suraj",
            subtitle = "Smart flow",
            icon = Icons.Rounded.Sms,
            accent = JarvisNeonCyan,
            command = "Suraj bhai ko WhatsApp message bhejo"
        ),
        QuickActionSpec(
            title = "YouTube Lofi",
            subtitle = "Search & play",
            icon = Icons.Rounded.PlayCircle,
            accent = JarvisIndigo,
            command = "YouTube pe lofi music search karo"
        ),
        QuickActionSpec(
            title = "Weather",
            subtitle = "Mausam report",
            icon = Icons.Rounded.Cloud,
            accent = jarvisColors.electricAccent,
            command = "Mujhe weather batao"
        ),
        QuickActionSpec(
            title = "Battery HUD",
            subtitle = "Power telemetry",
            icon = Icons.Rounded.BatteryChargingFull,
            accent = StatusAmber,
            command = "Battery kitni hai?"
        ),
        QuickActionSpec(
            title = "Flashlight",
            subtitle = "Torch toggle",
            icon = Icons.Rounded.FlashlightOn,
            accent = JarvisNeonCyan,
            command = "torch jalao"
        )
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Centerpiece Animated AI Core Visualizer
        item {
            GlassCard(
                glowAccent = jarvisColors.cyanGlow,
                contentPadding = PaddingValues(vertical = 20.dp, horizontal = 14.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SciFiStatusBadge(
                            label = "LANG: ${detectedLanguage.name}",
                            dotColor = jarvisColors.cyanGlow
                        )
                        SciFiStatusBadge(
                            label = if (permissions.isAccessibilityConnected) "CTRL READY" else "CTRL LIMITED",
                            dotColor = if (permissions.isAccessibilityConnected) StatusGreen else StatusAmber
                        )
                    }

                    JarvisVoiceVisualizer(
                        visualState = visualState,
                        rmsDb = rmsDb,
                        partialTranscript = partialTranscript,
                        hasMicPermission = permissions.hasMicPermission,
                        onToggleListening = onToggleListening
                    )

                    if (!listenerError.isNullOrBlank()) {
                        Text(
                            text = listenerError,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusRed
                        )
                    }

                    // Continuous Hands-Free Switch Strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = jarvisColors.glassSurfaceElevated.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(14.dp)
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Continuous Hands-Free Mode",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Auto-restarts mic for seamless conversation",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = continuousEnabled,
                            onCheckedChange = onContinuousToggle
                        )
                    }
                }
            }
        }

        // Active Context Memory Card (shown when a multi-turn flow or call is active)
        item {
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
        }

        // Permissions & System Bridges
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

        // Functional Quick Neural Actions Grid (2 columns)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SciFiSectionHeader(
                    title = "Quick Neural Commands",
                    subtitle = "Tap any tile to execute immediately",
                    trailing = {
                        TextButton(onClick = onNavigateToChat) {
                            Text("Open AI Chat")
                        }
                    }
                )

                quickActions.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { action ->
                            QuickActionGlassTile(
                                action = action,
                                onClick = { onSubmitTextCommand(action.command) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // System Wifi Quick Tile + Latest History Preview
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SciFiSectionHeader(
                    title = "Last Telemetry",
                    subtitle = "$totalLogsCount commands in history",
                    trailing = {
                        TextButton(onClick = onNavigateToHistory) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Full History")
                        }
                    }
                )

                if (latestLog != null) {
                    GlassCard(
                        glowAccent = if (latestLog.success) StatusGreen else StatusRed,
                        cornerRadius = 16.dp,
                        onClick = onNavigateToHistory,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "\"${latestLog.rawTranscript}\"",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = latestLog.parsedSummary,
                                style = MaterialTheme.typography.labelMedium,
                                color = jarvisColors.cyanGlow
                            )
                            Text(
                                text = latestLog.resultMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    GlassCard(
                        cornerRadius = 16.dp,
                        onClick = { onSubmitTextCommand("Wi-Fi settings kholo") },
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Wifi,
                                contentDescription = null,
                                tint = jarvisColors.cyanGlow
                            )
                            Text(
                                text = "Ready for voice or AI chat commands in Hindi, English & Hinglish.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionGlassTile(
    action: QuickActionSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        glowAccent = action.accent,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(12.dp),
        onClick = onClick
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(action.accent.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = action.icon,
                    contentDescription = action.title,
                    tint = action.accent,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = action.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = action.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
