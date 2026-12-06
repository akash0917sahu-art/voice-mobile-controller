package com.voicemobile.controller.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voicemobile.controller.domain.model.CommandLogEntry
import com.voicemobile.controller.ui.theme.JarvisTheme
import com.voicemobile.controller.ui.theme.StatusAmber
import com.voicemobile.controller.ui.theme.StatusGreen
import com.voicemobile.controller.ui.theme.StatusRed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CommandLogSection(
    logs: List<CommandLogEntry>,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier,
    onRerunCommand: ((String) -> Unit)? = null
) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SciFiSectionHeader(
            title = "Recent Activity",
            subtitle = if (logs.isEmpty()) "No commands logged yet" else "${logs.size} interactions recorded",
            trailing = {
                if (logs.isNotEmpty()) {
                    IconButton(onClick = onClearLogs) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear history logs",
                            tint = JarvisTheme.colors.electricAccent
                        )
                    }
                }
            }
        )

        if (logs.isEmpty()) {
            GlassCard(contentPadding = PaddingValues(18.dp)) {
                Text(
                    text = "Tap the JARVIS core or type a command in Hindi, English, or Hinglish to see live neural logs here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                logs.forEach { entry ->
                    CommandLogItemCard(
                        entry = entry,
                        formattedTime = timeFormatter.format(Date(entry.timestampMillis)),
                        onRerunCommand = onRerunCommand
                    )
                }
            }
        }
    }
}

@Composable
fun CommandLogItemCard(
    entry: CommandLogEntry,
    formattedTime: String,
    onRerunCommand: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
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

    GlassCard(
        modifier = modifier,
        glowAccent = statusColor,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = statusIcon,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "\"${entry.rawTranscript}\"",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = entry.parsedSummary,
                    style = MaterialTheme.typography.labelMedium,
                    color = jarvisColors.cyanGlow
                )
                Text(
                    text = entry.resultMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (onRerunCommand != null && entry.rawTranscript.isNotBlank()) {
                IconButton(
                    onClick = { onRerunCommand(entry.rawTranscript) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay,
                        contentDescription = "Re-run command",
                        tint = jarvisColors.electricAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
