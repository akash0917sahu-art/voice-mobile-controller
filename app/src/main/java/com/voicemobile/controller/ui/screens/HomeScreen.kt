package com.voicemobile.controller.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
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
import com.voicemobile.controller.data.UserSettings
import com.voicemobile.controller.domain.model.CommandLogEntry
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.executor.DeviceCallState
import com.voicemobile.controller.ui.ConnectedAppsStatus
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
    settings: UserSettings,
    permissions: PermissionStatus,
    connectedApps: ConnectedAppsStatus,
    listenerState: ListenerState,
    isThinking: Boolean,
    isSpeaking: Boolean,
    rmsDb: Float,
    partialTranscript: String,
    listenerError: String?,
    lastStatusNote: String? = null,
    conversationState: ConversationState,
    detectedLanguage: LanguageStyle,
    callState: DeviceCallState,
    latestLog: CommandLogEntry?,
    totalLogsCount: Int,
    openTasksCount: Int,
    diagnosticIssueCount: Int,
    onToggleListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onContinuousToggle: (Boolean) -> Unit,
    onWakeWordToggle: (Boolean) -> Unit,
    onRequestMic: () -> Unit,
    onRequestContactsAndCall: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationAccessSettings: () -> Unit,
    onOpenWriteSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onSubmitTextCommand: (String) -> Unit,
    onNavigateToChat: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToMemory: () -> Unit,
    onNavigateToDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val jarvisColors = JarvisTheme.colors
    val visualState = resolveJarvisVisualState(
        listenerState = listenerState,
        isThinking = isThinking,
        isSpeaking = isSpeaking
    )

    val aiStatusText = when {
        settings.aiBrainEnabled && settings.aiApiKey.isNotBlank() && connectedApps.internetConnected ->
            "${settings.aiProvider.name.take(6)} ONLINE"
        settings.aiBrainEnabled && settings.aiApiKey.isNotBlank() ->
            "AI OFFLINE • NLU"
        else -> "OFFLINE NLU"
    }
    val aiStatusColor = if (settings.aiBrainEnabled && settings.aiApiKey.isNotBlank() && connectedApps.internetConnected) {
        StatusGreen
    } else {
        jarvisColors.cyanGlow
    }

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
            title = "Notifications",
            subtitle = "Read & summarize",
            icon = Icons.Rounded.NotificationsActive,
            accent = StatusAmber,
            command = "Notifications padho"
        ),
        QuickActionSpec(
            title = "Today's Date",
            subtitle = "Aaj ki tarikh",
            icon = Icons.Rounded.CalendarToday,
            accent = jarvisColors.electricAccent,
            command = "Aaj ki tarikh kya hai?"
        ),
        QuickActionSpec(
            title = "5 Min Timer",
            subtitle = "Quick countdown",
            icon = Icons.Rounded.Alarm,
            accent = JarvisIndigo,
            command = "5 minute ka timer lagao"
        ),
        QuickActionSpec(
            title = "Music Play/Pause",
            subtitle = "Media toggle",
            icon = Icons.Rounded.MusicNote,
            accent = JarvisNeonCyan,
            command = "music play pause"
        ),
        QuickActionSpec(
            title = "Read Screen",
            subtitle = "Screen par kya hai?",
            icon = Icons.Rounded.RemoveRedEye,
            accent = JarvisIndigo,
            command = "Screen par kya hai?"
        ),
        QuickActionSpec(
            title = "Device Info",
            subtitle = "RAM, Storage, OS",
            icon = Icons.Rounded.PhoneAndroid,
            accent = jarvisColors.cyanGlow,
            command = "Device info batao"
        ),
        QuickActionSpec(
            title = "Flashlight",
            subtitle = "Torch toggle",
            icon = Icons.Rounded.FlashlightOn,
            accent = StatusAmber,
            command = "torch jalao"
        ),
        QuickActionSpec(
            title = "Weather",
            subtitle = "Mausam report",
            icon = Icons.Rounded.Cloud,
            accent = jarvisColors.electricAccent,
            command = "Mujhe weather batao"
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
                contentPadding = PaddingValues(vertical = 18.dp, horizontal = 14.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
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
                            label = aiStatusText,
                            dotColor = aiStatusColor
                        )
                    }

                    JarvisVoiceVisualizer(
                        visualState = visualState,
                        rmsDb = rmsDb,
                        partialTranscript = partialTranscript,
                        hasMicPermission = permissions.hasMicPermission,
                        onToggleListening = onToggleListening
                    )

                    AnimatedVisibility(visible = isSpeaking) {
                        FilledTonalButton(
                            onClick = onStopSpeaking,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = StatusRed.copy(alpha = 0.2f),
                                contentColor = StatusRed
                            )
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = "Interrupt speech",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Interrupt / Stop Speaking")
                        }
                    }

                    if (!listenerError.isNullOrBlank()) {
                        Text(
                            text = listenerError,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusRed
                        )
                    } else if (!lastStatusNote.isNullOrBlank() && listenerState == ListenerState.IDLE) {
                        Text(
                            text = lastStatusNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = jarvisColors.cyanGlow
                        )
                    }

                    // Continuous & Wake-Word Toggle Strip
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = jarvisColors.glassSurfaceElevated.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(14.dp)
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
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
                                    text = "Foreground mic listener for continuous commands",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.continuousListenEnabled,
                                onCheckedChange = onContinuousToggle
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Wake Word (\"Hey JARVIS\") Gate",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = if (settings.wakeWordEnabled) {
                                        "Hands-free requires \"JARVIS\" (tapping Core runs directly)"
                                    } else {
                                        "Off: executes all spoken phrases immediately"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.wakeWordEnabled,
                                onCheckedChange = onWakeWordToggle
                            )
                        }
                    }
                }
            }
        }

        // Active Context Memory Card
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

        // Connected Apps & Live Android Bridge Status
        item {
            GlassCard(
                glowAccent = jarvisColors.electricAccent,
                contentPadding = PaddingValues(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SciFiSectionHeader(
                        title = "Connected Apps & Services",
                        subtitle = "Live Android package & bridge status"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SciFiStatusBadge(
                            label = if (connectedApps.whatsAppInstalled) "WhatsApp Ready" else "WhatsApp Missing",
                            dotColor = if (connectedApps.whatsAppInstalled) StatusGreen else StatusRed
                        )
                        SciFiStatusBadge(
                            label = if (connectedApps.youTubeInstalled) "YouTube Ready" else "YouTube Web",
                            dotColor = if (connectedApps.youTubeInstalled) StatusGreen else StatusAmber
                        )
                        SciFiStatusBadge(
                            label = if (connectedApps.mapsInstalled) "Maps Ready" else "Maps Geo",
                            dotColor = if (connectedApps.mapsInstalled) StatusGreen else StatusAmber
                        )
                        SciFiStatusBadge(
                            label = if (permissions.isAccessibilityConnected) "UI Ctrl Active" else "UI Ctrl Off",
                            dotColor = if (permissions.isAccessibilityConnected) StatusGreen else StatusAmber
                        )
                        SciFiStatusBadge(
                            label = if (permissions.isNotificationAccessEnabled) "Notif Reader On" else "Notif Reader Off",
                            dotColor = if (permissions.isNotificationAccessEnabled) StatusGreen else StatusAmber
                        )
                    }
                }
            }
        }

        // Memory & Diagnostics Hub Cards
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionGlassTile(
                    action = QuickActionSpec(
                        title = "Memory & Tasks",
                        subtitle = "$openTasksCount active task(s)",
                        icon = Icons.Rounded.Memory,
                        accent = jarvisColors.cyanGlow,
                        command = ""
                    ),
                    onClick = onNavigateToMemory,
                    modifier = Modifier.weight(1f)
                )
                QuickActionGlassTile(
                    action = QuickActionSpec(
                        title = "Diagnostics HUD",
                        subtitle = if (diagnosticIssueCount == 0) "All checks healthy" else "$diagnosticIssueCount attention item(s)",
                        icon = Icons.Rounded.HealthAndSafety,
                        accent = if (diagnosticIssueCount == 0) StatusGreen else StatusAmber,
                        command = ""
                    ),
                    onClick = onNavigateToDiagnostics,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Permissions & System HUD
        item {
            PermissionStatusSection(
                status = permissions,
                onRequestMic = onRequestMic,
                onRequestContactsAndCall = onRequestContactsAndCall,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onOpenNotificationAccessSettings = onOpenNotificationAccessSettings,
                onOpenWriteSettings = onOpenWriteSettings,
                onOpenOverlaySettings = onOpenOverlaySettings,
                onOpenBatterySettings = onOpenBatterySettings
            )
        }

        // Functional Quick Neural Actions Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SciFiSectionHeader(
                    title = "Quick Neural Commands",
                    subtitle = "Every tile runs real Android actions",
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

        // Latest History Preview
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
                        onClick = { onSubmitTextCommand("Battery kitni hai?") },
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BatteryChargingFull,
                                contentDescription = null,
                                tint = jarvisColors.cyanGlow
                            )
                            Text(
                                text = "Tap core or run any Hindi, English, or Hinglish command.",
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
