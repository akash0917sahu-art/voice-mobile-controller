package com.voicemobile.controller.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.PendingActionKind
import com.voicemobile.controller.domain.model.PipelineTrace
import com.voicemobile.controller.executor.DeviceCallState
import com.voicemobile.controller.ui.theme.JarvisTheme
import com.voicemobile.controller.ui.theme.StatusAmber
import com.voicemobile.controller.ui.theme.StatusGreen

@Composable
fun ActiveContextCard(
    conversationState: ConversationState,
    detectedLanguage: LanguageStyle,
    callState: DeviceCallState,
    onSelectChoice: (Int) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val jarvisColors = JarvisTheme.colors
    GlassCard(
        modifier = modifier,
        glowAccent = jarvisColors.cyanGlow,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "JARVIS Context Memory",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                SciFiStatusBadge(
                    label = detectedLanguage.name,
                    dotColor = jarvisColors.cyanGlow
                )
            }

            when (conversationState) {
                is ConversationState.AwaitingRecipient -> {
                    val label = if (conversationState.actionKind == PendingActionKind.WHATSAPP_MESSAGE) {
                        "WhatsApp message"
                    } else {
                        "phone call"
                    }
                    Text(
                        text = "Waiting for recipient contact name for $label.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedButton(onClick = onCancel) { Text("Cancel") }
                }

                is ConversationState.AwaitingContactChoice -> {
                    Text(
                        text = "Multiple contacts matched. Select one:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        conversationState.options.forEachIndexed { index, contact ->
                            FilledTonalButton(
                                onClick = { onSelectChoice(index) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("${index + 1}. ${contact.displayName} (${contact.phoneNumber})")
                            }
                        }
                    }
                    OutlinedButton(onClick = onCancel) { Text("Cancel") }
                }

                is ConversationState.AwaitingMessageBody -> {
                    Text(
                        text = "Recipient: ${conversationState.contactName} — waiting for your message text.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedButton(onClick = onCancel) { Text("Cancel") }
                }

                is ConversationState.AwaitingSendConfirmation -> {
                    Text(
                        text = "Ready for ${conversationState.contactName}: \"${conversationState.messageText}\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onConfirm,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = jarvisColors.electricAccent
                            )
                        ) {
                            Text("Confirm & Open WhatsApp")
                        }
                        OutlinedButton(onClick = onCancel) { Text("Cancel") }
                    }
                }

                is ConversationState.AwaitingCallConfirmation -> {
                    Text(
                        text = "Ready to call ${conversationState.contactName} (${conversationState.phoneNumber}). Confirm?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onConfirm,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StatusGreen
                            )
                        ) {
                            Text("Place Call")
                        }
                        OutlinedButton(onClick = onCancel) { Text("Cancel") }
                    }
                }

                is ConversationState.AwaitingSearchQuery -> {
                    Text(
                        text = "Waiting for search query${conversationState.appQuery?.let { " in $it" } ?: ""}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedButton(onClick = onCancel) { Text("Cancel") }
                }

                ConversationState.Idle -> Unit
            }

            if (callState == DeviceCallState.OFFHOOK || callState == DeviceCallState.RINGING) {
                SciFiStatusBadge(
                    label = "CALL ${callState.name}",
                    dotColor = StatusAmber
                )
            }
        }
    }
}

@Composable
fun PipelineTraceBanner(
    trace: PipelineTrace,
    modifier: Modifier = Modifier
) {
    val jarvisColors = JarvisTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = jarvisColors.glassSurface,
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = jarvisColors.glassBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AI Pipeline • ${trace.entities.source}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = jarvisColors.cyanGlow
                )
                Text(
                    text = trace.detectedLanguage.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val entityParts = buildList {
                add("intent=${trace.entities.intentName}")
                trace.entities.application?.let { add("app=$it") }
                trace.entities.contactName?.let { add("contact=$it") }
                trace.entities.searchQuery?.let { add("query=$it") }
                trace.entities.messageContent?.let { add("msg=\"$it\"") }
            }.joinToString(" • ")
            Text(
                text = entityParts,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Response: ${trace.result.spokenFeedback}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
