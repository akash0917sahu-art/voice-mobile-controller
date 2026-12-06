package com.voicemobile.controller.ui.screens

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voicemobile.controller.domain.model.CommandLogEntry
import com.voicemobile.controller.ui.components.CommandLogItemCard
import com.voicemobile.controller.ui.components.GlassCard
import com.voicemobile.controller.ui.theme.JarvisTheme
import com.voicemobile.controller.ui.theme.StatusAmber
import com.voicemobile.controller.ui.theme.StatusGreen
import com.voicemobile.controller.ui.theme.StatusRed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class HistoryFilter(val label: String) {
    ALL("All"),
    VERIFIED("Verified"),
    ATTENTION("Pending / Info"),
    FAILED("Failed")
}

@Composable
fun HistoryScreen(
    logs: List<CommandLogEntry>,
    onClearLogs: () -> Unit,
    onRerunCommand: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val jarvisColors = JarvisTheme.colors
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(HistoryFilter.ALL) }
    val timeFormatter = remember { SimpleDateFormat("dd MMM • HH:mm:ss", Locale.getDefault()) }

    val verifiedCount = remember(logs) { logs.count { it.success && it.verified } }
    val pendingCount = remember(logs) { logs.count { it.success && !it.verified } }
    val failedCount = remember(logs) { logs.count { !it.success } }

    val filteredLogs = remember(logs, searchQuery, selectedFilter) {
        val q = searchQuery.trim().lowercase(Locale.getDefault())
        logs.filter { entry ->
            val matchesFilter = when (selectedFilter) {
                HistoryFilter.ALL -> true
                HistoryFilter.VERIFIED -> entry.success && entry.verified
                HistoryFilter.ATTENTION -> entry.success && !entry.verified
                HistoryFilter.FAILED -> !entry.success
            }
            val matchesQuery = q.isEmpty() ||
                entry.rawTranscript.lowercase(Locale.getDefault()).contains(q) ||
                entry.parsedSummary.lowercase(Locale.getDefault()).contains(q) ||
                entry.resultMessage.lowercase(Locale.getDefault()).contains(q)
            matchesFilter && matchesQuery
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard(
                glowAccent = jarvisColors.cyanGlow,
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Command History & Telemetry",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Inspect spoken intents, verification states & re-run commands",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (logs.isNotEmpty()) {
                            OutlinedButton(
                                onClick = onClearLogs,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = "Clear history",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Clear")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HistoryStatBox(
                            label = "Total",
                            value = logs.size.toString(),
                            accent = jarvisColors.cyanGlow,
                            modifier = Modifier.weight(1f)
                        )
                        HistoryStatBox(
                            label = "Verified",
                            value = verifiedCount.toString(),
                            accent = StatusGreen,
                            modifier = Modifier.weight(1f)
                        )
                        HistoryStatBox(
                            label = "Follow-up",
                            value = pendingCount.toString(),
                            accent = StatusAmber,
                            modifier = Modifier.weight(1f)
                        )
                        HistoryStatBox(
                            label = "Failed",
                            value = failedCount.toString(),
                            accent = StatusRed,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = "Clear search"
                            )
                        }
                    }
                },
                placeholder = { Text("Search Hindi, English or Hinglish history...") }
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HistoryFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter.label) }
                    )
                }
            }
        }

        if (filteredLogs.isEmpty()) {
            item {
                GlassCard(contentPadding = PaddingValues(20.dp)) {
                    Text(
                        text = if (logs.isEmpty()) {
                            "No commands recorded yet. Use the Home AI Core or AI Chat screen to speak or run a command."
                        } else {
                            "No history entries match your current search or filter."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(filteredLogs, key = { it.id }) { entry ->
                CommandLogItemCard(
                    entry = entry,
                    formattedTime = timeFormatter.format(Date(entry.timestampMillis)),
                    onRerunCommand = onRerunCommand
                )
            }
        }
    }
}

@Composable
private fun HistoryStatBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        glowAccent = accent,
        cornerRadius = 12.dp,
        contentPadding = PaddingValues(vertical = 8.dp, horizontal = 6.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
