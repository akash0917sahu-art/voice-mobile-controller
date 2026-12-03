package com.voicemobile.controller.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.voicemobile.controller.voice.ListenerState

@Composable
fun MicControlCard(
    listenerState: ListenerState,
    continuousEnabled: Boolean,
    hasMicPermission: Boolean,
    rmsDb: Float,
    partialTranscript: String,
    lastParsedSummary: String?,
    errorMessage: String?,
    onMicClick: () -> Unit,
    onContinuousToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = listenerState != ListenerState.IDLE
    val pulseScale by animateFloatAsState(
        targetValue = if (listenerState == ListenerState.LISTENING) {
            1.08f + (rmsDb / 24f).coerceIn(0f, 0.35f)
        } else {
            1f
        },
        animationSpec = tween(durationMillis = 140),
        label = "micPulse"
    )
    val micContainerColor by animateColorAsState(
        targetValue = when (listenerState) {
            ListenerState.LISTENING -> MaterialTheme.colorScheme.error
            ListenerState.PROCESSING -> MaterialTheme.colorScheme.tertiary
            ListenerState.IDLE -> MaterialTheme.colorScheme.primary
        },
        label = "micColor"
    )

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Continuous Listen",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Hands-free loop with foreground notification",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = continuousEnabled,
                    onCheckedChange = onContinuousToggle
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(120.dp)
            ) {
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .scale(pulseScale)
                            .background(
                                color = micContainerColor.copy(alpha = 0.22f),
                                shape = CircleShape
                            )
                    )
                }

                FilledIconButton(
                    onClick = onMicClick,
                    modifier = Modifier.size(84.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = micContainerColor,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        imageVector = if (isActive) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (isActive) "Stop listening" else "Start listening",
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = when {
                    !hasMicPermission -> "Tap Mic to grant microphone permission"
                    listenerState == ListenerState.LISTENING -> "Listening… Speak in Hindi, Hinglish, or English"
                    listenerState == ListenerState.PROCESSING -> "Processing command…"
                    continuousEnabled -> "Continuous mode paused — tap Mic to resume"
                    else -> "Tap Mic and speak a command"
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )

            if (partialTranscript.isNotBlank() || !lastParsedSummary.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        if (partialTranscript.isNotBlank()) {
                            Text(
                                text = "\"$partialTranscript\"",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        if (!lastParsedSummary.isNullOrBlank()) {
                            Text(
                                text = "Intent: $lastParsedSummary",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
