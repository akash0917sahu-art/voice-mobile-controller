package com.voicemobile.controller.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voicemobile.controller.ui.PermissionStatus
import com.voicemobile.controller.ui.theme.JarvisTheme
import com.voicemobile.controller.ui.theme.StatusAmber
import com.voicemobile.controller.ui.theme.StatusGreen
import com.voicemobile.controller.ui.theme.StatusRed

@Composable
fun PermissionStatusSection(
    status: PermissionStatus,
    onRequestMic: () -> Unit,
    onRequestContactsAndCall: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationAccessSettings: () -> Unit,
    onOpenWriteSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val commGranted = status.hasContactsPermission && status.hasCallPhonePermission
    val coreGranted = status.hasMicPermission &&
        status.isAccessibilityConnected &&
        commGranted

    var expanded by remember(coreGranted) { mutableStateOf(!coreGranted) }

    val readyCount = listOf(
        status.hasMicPermission,
        commGranted,
        status.isAccessibilityConnected,
        status.isNotificationAccessEnabled,
        status.hasWriteSettingsPermission,
        status.hasOverlayPermission,
        status.isBatteryOptimizationIgnored
    ).count { it }

    GlassCard(
        modifier = modifier,
        glowAccent = if (coreGranted) StatusGreen else StatusAmber,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    SciFiStatusBadge(
                        label = "$readyCount/7 READY",
                        dotColor = if (coreGranted) StatusGreen else StatusAmber
                    )
                    Text(
                        text = "System Permissions & HUD",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Hide" else "Manage")
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (!status.isSpeechAvailable) {
                Text(
                    text = "Warning: Android SpeechRecognizer service is unavailable on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusRed
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PermissionItemRow(
                        icon = Icons.Rounded.Mic,
                        title = "Microphone Permission",
                        description = if (status.hasMicPermission) {
                            "Granted for Hindi/English/Hinglish voice capture"
                        } else {
                            "Required to capture spoken commands"
                        },
                        statusLabel = if (status.hasMicPermission) "Granted" else "Needed",
                        statusColor = if (status.hasMicPermission) StatusGreen else StatusRed,
                        actionLabel = if (status.hasMicPermission) null else "Allow",
                        onAction = onRequestMic
                    )

                    val commSubtitle = when {
                        status.hasContactsPermission && status.hasCallPhonePermission && status.hasPhoneStatePermission ->
                            "Granted for smart contact lookup, calling & call monitoring"
                        status.hasContactsPermission && status.hasCallPhonePermission ->
                            "Contacts & call granted (phone state optional)"
                        status.hasContactsPermission ->
                            "Contacts granted; allow Phone for direct calls"
                        else -> "Required for Suraj/Papa contact search & calls"
                    }
                    PermissionItemRow(
                        icon = Icons.Rounded.Contacts,
                        title = "Contacts & Calling",
                        description = commSubtitle,
                        statusLabel = if (commGranted) "Granted" else "Needed",
                        statusColor = if (commGranted) StatusGreen else StatusAmber,
                        actionLabel = if (commGranted) null else "Allow",
                        onAction = onRequestContactsAndCall
                    )

                    val accSubtitle = when {
                        status.isAccessibilityConnected ->
                            "Connected for Back, Home, Scroll, Tap & WhatsApp verification"
                        status.isAccessibilityEnabledInSettings ->
                            "Enabled in settings, waiting for Android service bind"
                        else -> "Enable JARVIS Accessibility Service"
                    }
                    PermissionItemRow(
                        icon = Icons.Rounded.AccessibilityNew,
                        title = "Accessibility Service",
                        description = accSubtitle,
                        statusLabel = if (status.isAccessibilityConnected) "Connected" else "Off",
                        statusColor = if (status.isAccessibilityConnected) StatusGreen else StatusAmber,
                        actionLabel = if (status.isAccessibilityConnected) "Settings" else "Enable",
                        onAction = onOpenAccessibilitySettings
                    )

                    PermissionItemRow(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Notification Reader Access",
                        description = if (status.isNotificationAccessEnabled) {
                            "Connected (OTP & banking alerts stay hidden for privacy)"
                        } else {
                            "Optional: allows reading & summarizing WhatsApp/app notifications"
                        },
                        statusLabel = if (status.isNotificationAccessEnabled) "Active" else "Off",
                        statusColor = if (status.isNotificationAccessEnabled) StatusGreen else StatusAmber,
                        actionLabel = if (status.isNotificationAccessEnabled) "Settings" else "Enable",
                        onAction = onOpenNotificationAccessSettings
                    )

                    PermissionItemRow(
                        icon = Icons.Rounded.Brightness6,
                        title = "System Brightness Control",
                        description = if (status.hasWriteSettingsPermission) {
                            "Granted to adjust screen brightness by voice"
                        } else {
                            "Optional: Modify System Settings needed for voice brightness"
                        },
                        statusLabel = if (status.hasWriteSettingsPermission) "Granted" else "Optional",
                        statusColor = if (status.hasWriteSettingsPermission) StatusGreen else StatusAmber,
                        actionLabel = if (status.hasWriteSettingsPermission) null else "Allow",
                        onAction = onOpenWriteSettings
                    )

                    PermissionItemRow(
                        icon = Icons.Rounded.Layers,
                        title = "Floating Overlay",
                        description = if (status.hasOverlayPermission) {
                            "Allowed for floating mic HUD over apps"
                        } else {
                            "Optional floating permission"
                        },
                        statusLabel = if (status.hasOverlayPermission) "Allowed" else "Optional",
                        statusColor = if (status.hasOverlayPermission) StatusGreen else StatusAmber,
                        actionLabel = if (status.hasOverlayPermission) null else "Grant",
                        onAction = onOpenOverlaySettings
                    )

                    PermissionItemRow(
                        icon = Icons.Rounded.BatteryChargingFull,
                        title = "Background Battery Access",
                        description = if (status.isBatteryOptimizationIgnored) {
                            "Unrestricted for reliable continuous / wake-word listening"
                        } else {
                            "Recommended if continuous mic stops in background"
                        },
                        statusLabel = if (status.isBatteryOptimizationIgnored) "Unrestricted" else "Optimized",
                        statusColor = if (status.isBatteryOptimizationIgnored) StatusGreen else StatusAmber,
                        actionLabel = if (status.isBatteryOptimizationIgnored) null else "Configure",
                        onAction = onOpenBatterySettings
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionItemRow(
    icon: ImageVector,
    title: String,
    description: String,
    statusLabel: String,
    statusColor: Color,
    actionLabel: String?,
    onAction: () -> Unit
) {
    val jarvisColors = JarvisTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = jarvisColors.glassSurfaceElevated.copy(alpha = 0.65f),
                shape = RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(statusColor.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Icon(
                    imageVector = if (statusColor == StatusGreen) {
                        Icons.Rounded.CheckCircle
                    } else {
                        Icons.Rounded.Warning
                    },
                    contentDescription = statusLabel,
                    tint = statusColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (actionLabel != null) {
            Spacer(modifier = Modifier.width(8.dp))
            FilledTonalButton(
                onClick = onAction,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = jarvisColors.electricAccent.copy(alpha = 0.2f),
                    contentColor = jarvisColors.cyanGlow
                )
            ) {
                Text(text = actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
