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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voicemobile.controller.ui.CommandDebugSnapshot
import com.voicemobile.controller.ui.DiagnosticActionType
import com.voicemobile.controller.ui.DiagnosticItem
import com.voicemobile.controller.ui.DiagnosticSeverity
import com.voicemobile.controller.ui.SystemDiagnosticsSnapshot
import com.voicemobile.controller.ui.components.GlassCard
import com.voicemobile.controller.ui.components.SciFiStatusBadge
import com.voicemobile.controller.ui.theme.JarvisTheme
import com.voicemobile.controller.ui.theme.StatusAmber
import com.voicemobile.controller.ui.theme.StatusGreen
import com.voicemobile.controller.ui.theme.StatusRed

@Composable
fun DiagnosticsScreen(
    snapshot: SystemDiagnosticsSnapshot,
    debugSnapshot: CommandDebugSnapshot = CommandDebugSnapshot(),
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onRetryLastCommand: () -> Unit = {},
    onExecuteFix: (DiagnosticActionType) -> Unit,
    modifier: Modifier = Modifier
) {
    val jarvisColors = JarvisTheme.colors

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard(
                glowAccent = if (snapshot.issueCount == 0) StatusGreen else StatusAmber,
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
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = jarvisColors.cyanGlow
                                )
                            }
                            Column {
                                Text(
                                    text = "Self-Diagnostic HUD",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Live real-time permission, API & hardware verification",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = onRefresh) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Re-check diagnostics",
                                tint = jarvisColors.cyanGlow
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SciFiStatusBadge(
                            label = if (snapshot.onlineModeAvailable) "ONLINE MODE READY" else "OFFLINE MODE ONLY",
                            dotColor = if (snapshot.onlineModeAvailable) StatusGreen else StatusAmber
                        )
                        SciFiStatusBadge(
                            label = if (snapshot.issueCount == 0) "ALL CHECKS HEALTHY" else "${snapshot.issueCount} ATTENTION ITEMS",
                            dotColor = if (snapshot.issueCount == 0) StatusGreen else StatusAmber
                        )
                    }
                }
            }
        }

        // Developer Command Pipeline Debugger Card (no API keys or sensitive tokens)
        item {
            GlassCard(glowAccent = jarvisColors.cyanGlow, contentPadding = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Developer Command Debugger",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = jarvisColors.cyanGlow
                        )
                        FilledTonalButton(
                            onClick = onRetryLastCommand,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Retry", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    DebugSnapshotRow("executionId", debugSnapshot.executionId)
                    DebugSnapshotRow("recognizedText", debugSnapshot.recognizedText.ifBlank { "(none yet)" })
                    DebugSnapshotRow("detectedLanguage", debugSnapshot.detectedLanguage)
                    DebugSnapshotRow("detectedIntent", debugSnapshot.detectedIntent)
                    DebugSnapshotRow("selectedApp", debugSnapshot.selectedApp)
                    DebugSnapshotRow("selectedContact", debugSnapshot.selectedContact)
                    DebugSnapshotRow("actionExecuted", debugSnapshot.actionExecuted)
                    DebugSnapshotRow("executionResult", debugSnapshot.executionResult)
                    DebugSnapshotRow("errorDetails", debugSnapshot.errorDetails)
                    DebugSnapshotRow("aiStatus", debugSnapshot.aiStatus)
                    DebugSnapshotRow("ttsStatus", debugSnapshot.ttsStatus)
                }
            }
        }

        // Online vs Offline Clarity Card
        item {
            GlassCard(glowAccent = jarvisColors.electricAccent, contentPadding = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Online vs Offline Capability Matrix",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = jarvisColors.cyanGlow
                    )
                    Text(
                        text = "• Works Offline: App launch, Torch, Volume, Brightness, Alarms/Timers, Local Tasks, Contacts/Calls (SIM), Local Semantic NLU.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "• Requires Internet: Live Weather, Google Web Search, Cloud AI LLM (Gemini / OpenAI), Maps real-time routing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(snapshot.items, key = { it.id }) { item ->
            DiagnosticItemCard(item = item, onExecuteFix = onExecuteFix)
        }
    }
}

@Composable
private fun DiagnosticItemCard(
    item: DiagnosticItem,
    onExecuteFix: (DiagnosticActionType) -> Unit
) {
    val jarvisColors = JarvisTheme.colors
    val color = when (item.severity) {
        DiagnosticSeverity.OK -> StatusGreen
        DiagnosticSeverity.WARNING -> StatusAmber
        DiagnosticSeverity.CRITICAL -> StatusRed
    }
    val icon = when (item.severity) {
        DiagnosticSeverity.OK -> Icons.Rounded.CheckCircle
        DiagnosticSeverity.WARNING -> Icons.Rounded.Warning
        DiagnosticSeverity.CRITICAL -> Icons.Rounded.ErrorOutline
    }

    GlassCard(glowAccent = color, cornerRadius = 16.dp, contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                SciFiStatusBadge(label = item.statusText, dotColor = color)
            }
            Text(
                text = "Why / Status: ${item.reason}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Required: ${item.requiredSetting} • Solution: ${item.suggestedSolution}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (item.fixLabel != null && item.actionType != DiagnosticActionType.NONE) {
                FilledTonalButton(
                    onClick = { onExecuteFix(item.actionType) },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = jarvisColors.electricAccent.copy(alpha = 0.22f),
                        contentColor = jarvisColors.cyanGlow
                    )
                ) {
                    Text(item.fixLabel)
                }
            }
        }
    }
}

@Composable
private fun DebugSnapshotRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = JarvisTheme.colors.electricAccent,
            modifier = Modifier.width(126.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
