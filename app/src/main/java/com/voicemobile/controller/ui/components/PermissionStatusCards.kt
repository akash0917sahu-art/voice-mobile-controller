package com.voicemobile.controller.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voicemobile.controller.ui.PermissionStatus
import com.voicemobile.controller.ui.theme.StatusAmber
import com.voicemobile.controller.ui.theme.StatusGreen
import com.voicemobile.controller.ui.theme.StatusRed

@Composable
fun PermissionStatusSection(
    status: PermissionStatus,
    onRequestMic: () -> Unit,
    onRequestContactsAndCall: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "System Permissions",
            style = MaterialTheme.typography.titleMedium
        )

        PermissionCard(
            icon = Icons.Rounded.Mic,
            title = "Microphone",
            subtitle = if (status.hasMicPermission) {
                if (status.isSpeechAvailable) "Ready for Hindi, English & Hinglish voice recognition"
                else "Permission granted, but speech recognizer unavailable"
            } else {
                "Required to hear voice commands"
            },
            statusLabel = if (status.hasMicPermission) "Granted" else "Required",
            statusColor = if (status.hasMicPermission) StatusGreen else StatusRed,
            actionLabel = if (status.hasMicPermission) null else "Grant",
            onActionClick = onRequestMic
        )

        val allCommGranted = status.hasContactsPermission &&
            status.hasCallPhonePermission &&
            status.hasPhoneStatePermission
        val commSubtitle = when {
            allCommGranted -> "Contacts lookup, direct calling & call-state monitoring ready"
            status.hasContactsPermission -> "Contacts granted; grant Phone permissions for direct calling"
            else -> "Needed to look up contacts & place voice-confirmed calls"
        }
        PermissionCard(
            icon = Icons.Rounded.Contacts,
            title = "Contacts & Calling",
            subtitle = commSubtitle,
            statusLabel = when {
                allCommGranted -> "Ready"
                status.hasContactsPermission -> "Partial"
                else -> "Needed"
            },
            statusColor = when {
                allCommGranted -> StatusGreen
                status.hasContactsPermission -> StatusAmber
                else -> StatusRed
            },
            actionLabel = if (allCommGranted) null else "Grant",
            onActionClick = onRequestContactsAndCall
        )

        val accessibilitySubtitle = when {
            status.isAccessibilityConnected -> "Connected: taps, scrolling, WhatsApp draft/send & navigation active"
            status.isAccessibilityEnabledInSettings -> "Enabled in settings; awaiting system binding"
            else -> "Required for taps, scrolling, typing & verified WhatsApp send"
        }
        PermissionCard(
            icon = Icons.Rounded.AccessibilityNew,
            title = "Accessibility Service",
            subtitle = accessibilitySubtitle,
            statusLabel = if (status.isAccessibilityConnected) "Active" else "Off",
            statusColor = when {
                status.isAccessibilityConnected -> StatusGreen
                status.isAccessibilityEnabledInSettings -> StatusAmber
                else -> StatusRed
            },
            actionLabel = if (status.isAccessibilityConnected) "Settings" else "Enable",
            onActionClick = onOpenAccessibilitySettings
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactPermissionCard(
                icon = Icons.Rounded.Layers,
                title = "Overlay",
                granted = status.hasOverlayPermission,
                optionalLabel = "Optional",
                onClick = onOpenOverlaySettings,
                modifier = Modifier.weight(1f)
            )
            CompactPermissionCard(
                icon = Icons.Rounded.BatteryChargingFull,
                title = "Battery",
                granted = status.isBatteryOptimizationIgnored,
                optionalLabel = "Unrestricted",
                onClick = onOpenBatterySettings,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    statusLabel: String,
    statusColor: Color,
    actionLabel: String?,
    onActionClick: () -> Unit
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium
                    )
                    StatusPill(label = statusLabel, color = statusColor)
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (actionLabel != null) {
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalButton(onClick = onActionClick) {
                    Text(text = actionLabel)
                }
            }
        }
    }
}

@Composable
private fun CompactPermissionCard(
    icon: ImageVector,
    title: String,
    granted: Boolean,
    optionalLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        onClick = onClick,
        modifier = modifier,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (granted) StatusGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (granted) "Enabled" else optionalLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (granted) StatusGreen else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (granted) StatusGreen else StatusAmber,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun StatusPill(label: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = label,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}
