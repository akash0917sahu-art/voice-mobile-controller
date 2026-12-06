package com.voicemobile.controller.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.voicemobile.controller.data.AiProvider
import com.voicemobile.controller.data.AppThemeMode
import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.data.UserSettings
import com.voicemobile.controller.domain.model.CommandAlias
import com.voicemobile.controller.domain.model.SafeAliasTarget
import com.voicemobile.controller.executor.AiDiagnostics
import com.voicemobile.controller.ui.components.GlassCard
import com.voicemobile.controller.ui.theme.JarvisIndigo
import com.voicemobile.controller.ui.theme.JarvisTheme
import com.voicemobile.controller.ui.theme.StatusRed
import com.voicemobile.controller.voice.TtsVoiceOption
import com.voicemobile.controller.voice.VoiceLanguage
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: UserSettings,
    aliases: List<CommandAlias>,
    availableTtsVoices: List<TtsVoiceOption>,
    aiDiagnostics: AiDiagnostics,
    aiTestStatus: String?,
    bridgeStatusMessage: String?,
    isRootBinaryPresent: Boolean,
    isRishBinaryPresent: Boolean,
    onThemeModeSelected: (AppThemeMode) -> Unit,
    onLanguageSelected: (VoiceLanguage) -> Unit,
    onTtsToggle: (Boolean) -> Unit,
    onTtsRateChange: (Float) -> Unit,
    onTtsPitchChange: (Float) -> Unit,
    onTtsVolumeChange: (Float) -> Unit,
    onTtsVoiceSelected: (String?) -> Unit,
    onContinuousToggle: (Boolean) -> Unit,
    onWakeWordToggle: (Boolean) -> Unit,
    onPrivacyMaskNotifToggle: (Boolean) -> Unit,
    onSaveAiBrain: (Boolean, AiProvider, String, String, String) -> Unit,
    onTestAiBrain: () -> Unit,
    onAddAlias: (String, SafeAliasTarget, String?) -> Unit,
    onUpdateAlias: (String, String, SafeAliasTarget, String?) -> Unit,
    onRemoveAlias: (String) -> Unit,
    onClearMemory: () -> Unit,
    onOpenMemoryScreen: () -> Unit,
    onOpenDiagnosticsScreen: () -> Unit,
    onBridgeModeSelected: (PrivilegedBridgeMode) -> Unit,
    onTestBridge: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationAccessSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val jarvisColors = JarvisTheme.colors
    var aiEnabledDraft by remember(settings.aiBrainEnabled) { mutableStateOf(settings.aiBrainEnabled) }
    var aiProviderDraft by remember(settings.aiProvider) { mutableStateOf(settings.aiProvider) }
    var aiKeyDraft by remember(settings.aiApiKey) { mutableStateOf(settings.aiApiKey) }
    var aiModelDraft by remember(settings.aiModelName) { mutableStateOf(settings.aiModelName) }
    var aiBaseUrlDraft by remember(settings.aiBaseUrl) { mutableStateOf(settings.aiBaseUrl) }

    var aliasPhraseDraft by rememberSaveable { mutableStateOf("") }
    var aliasArgDraft by rememberSaveable { mutableStateOf("") }
    var selectedAliasTarget by remember { mutableStateOf(SafeAliasTarget.NAVIGATE_HOME) }
    var showTargetMenu by remember { mutableStateOf(false) }
    var showVoiceMenu by remember { mutableStateOf(false) }
    var editingAlias by remember { mutableStateOf<CommandAlias?>(null) }
    var editPhraseDraft by remember { mutableStateOf("") }
    var editTargetDraft by remember { mutableStateOf(SafeAliasTarget.NAVIGATE_HOME) }
    var editArgDraft by remember { mutableStateOf("") }
    var showEditTargetMenu by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Appearance / Theme Switcher Card
        item {
            GlassCard(glowAccent = jarvisColors.cyanGlow) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Contrast,
                            contentDescription = null,
                            tint = jarvisColors.cyanGlow
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "HUD Appearance & Theme",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "Switch between Dark Sci-Fi Navy, Light Holo Glass, or your Android system theme.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    AppThemeMode.entries.forEach { mode ->
                        val label = when (mode) {
                            AppThemeMode.DARK_SCI_FI -> "Dark Sci-Fi (Default)"
                            AppThemeMode.LIGHT_HOLO -> "Light Holo Glass"
                            AppThemeMode.SYSTEM -> "Follow Android System"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onThemeModeSelected(mode) }
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.themeMode == mode,
                                onClick = { onThemeModeSelected(mode) }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }

        // Language Selection Card
        item {
            GlassCard(glowAccent = jarvisColors.electricAccent) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Translate,
                            contentDescription = null,
                            tint = jarvisColors.cyanGlow
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Preferred Language & Detection",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Auto-Detect automatically matches Hindi, English, or Hinglish based on how you speak.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    VoiceLanguage.entries.forEach { language ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onLanguageSelected(language) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.language == language,
                                onClick = { onLanguageSelected(language) }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = language.displayName,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }

        // Voice & TTS Card
        item {
            GlassCard(glowAccent = jarvisColors.cyanGlow) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = jarvisColors.cyanGlow
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Natural Voice & Feedback",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Spoken JARVIS Confirmation", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Speaks natural Hindi/English/Hinglish feedback and pauses mic while speaking",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.ttsEnabled,
                            onCheckedChange = onTtsToggle
                        )
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Voice Speed", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${String.format(Locale.US, "%.2f", settings.ttsSpeechRate)}x",
                                style = MaterialTheme.typography.labelMedium,
                                color = jarvisColors.cyanGlow
                            )
                        }
                        Slider(
                            value = settings.ttsSpeechRate,
                            onValueChange = onTtsRateChange,
                            valueRange = 0.75f..1.5f
                        )
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Voice Pitch", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${String.format(Locale.US, "%.2f", settings.ttsPitch)}x",
                                style = MaterialTheme.typography.labelMedium,
                                color = jarvisColors.cyanGlow
                            )
                        }
                        Slider(
                            value = settings.ttsPitch,
                            onValueChange = onTtsPitchChange,
                            valueRange = 0.75f..1.35f
                        )
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Voice Volume", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${(settings.ttsVolume * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = jarvisColors.cyanGlow
                            )
                        }
                        Slider(
                            value = settings.ttsVolume,
                            onValueChange = onTtsVolumeChange,
                            valueRange = 0.2f..1.0f
                        )
                    }

                    // Voice Selection Picker
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Voice Selection", style = MaterialTheme.typography.bodyMedium)
                            val activeVoiceLabel = availableTtsVoices.firstOrNull {
                                it.name == settings.ttsVoiceName
                            }?.label ?: "Auto Best (Hindi/English)"
                            Text(
                                text = activeVoiceLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = jarvisColors.cyanGlow
                            )
                        }
                        OutlinedButton(onClick = { showVoiceMenu = true }) {
                            Text("Choose")
                        }
                        DropdownMenu(
                            expanded = showVoiceMenu,
                            onDismissRequest = { showVoiceMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Auto Best (Recommended)") },
                                onClick = {
                                    onTtsVoiceSelected(null)
                                    showVoiceMenu = false
                                }
                            )
                            availableTtsVoices.forEach { voice ->
                                DropdownMenuItem(
                                    text = { Text(voice.label) },
                                    onClick = {
                                        onTtsVoiceSelected(voice.name)
                                        showVoiceMenu = false
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = jarvisColors.glassBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Continuous Listening Mode", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Keeps a microphone foreground service active for hands-free control",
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
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Wake Word (\"JARVIS\") Gate", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "When ON, hands-free voice only triggers after hearing \"JARVIS\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.wakeWordEnabled,
                            onCheckedChange = onWakeWordToggle
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenAccessibilitySettings,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Accessibility")
                        }
                        OutlinedButton(
                            onClick = onOpenNotificationAccessSettings,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Notifications")
                        }
                        OutlinedButton(
                            onClick = onOpenBatterySettings,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Battery")
                        }
                    }
                }
            }
        }

        // AI Language Model Brain Card
        item {
            GlassCard(glowAccent = JarvisIndigo) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Psychology,
                            contentDescription = null,
                            tint = JarvisIndigo
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "AI Language Model Brain (Optional)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "Local Semantic NLU always runs offline first. Enable optional AI fallback (Gemini or OpenAI-compatible) for complex everyday sentences. API keys are encrypted via Android Keystore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Use AI LLM fallback", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = aiEnabledDraft,
                            onCheckedChange = {
                                aiEnabledDraft = it
                                onSaveAiBrain(it, aiProviderDraft, aiKeyDraft, aiModelDraft, aiBaseUrlDraft)
                            }
                        )
                    }
                    AiProvider.entries.forEach { provider ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    aiProviderDraft = provider
                                    aiModelDraft = provider.defaultModel
                                    onSaveAiBrain(aiEnabledDraft, provider, aiKeyDraft, provider.defaultModel, aiBaseUrlDraft)
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = aiProviderDraft == provider,
                                onClick = {
                                    aiProviderDraft = provider
                                    aiModelDraft = provider.defaultModel
                                    onSaveAiBrain(aiEnabledDraft, provider, aiKeyDraft, provider.defaultModel, aiBaseUrlDraft)
                                }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(provider.displayName, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    OutlinedTextField(
                        value = aiKeyDraft,
                        onValueChange = { aiKeyDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text("API Key (Keystore encrypted)") }
                    )
                    OutlinedTextField(
                        value = aiModelDraft,
                        onValueChange = { aiModelDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Model Name") }
                    )
                    if (aiProviderDraft == AiProvider.OPENAI_COMPATIBLE) {
                        OutlinedTextField(
                            value = aiBaseUrlDraft,
                            onValueChange = { aiBaseUrlDraft = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Chat Completions Endpoint URL") }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                onSaveAiBrain(
                                    aiEnabledDraft,
                                    aiProviderDraft,
                                    aiKeyDraft,
                                    aiModelDraft,
                                    aiBaseUrlDraft
                                )
                            }
                        ) {
                            Text("Save")
                        }
                        OutlinedButton(
                            onClick = {
                                onSaveAiBrain(
                                    aiEnabledDraft,
                                    aiProviderDraft,
                                    aiKeyDraft,
                                    aiModelDraft,
                                    aiBaseUrlDraft
                                )
                                onTestAiBrain()
                            }
                        ) {
                            Text("Test AI Brain")
                        }
                    }
                    if (!aiTestStatus.isNullOrBlank()) {
                        Text(
                            text = aiTestStatus,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = jarvisColors.cyanGlow
                        )
                    }
                    Text(
                        text = "AI Usage: ${aiDiagnostics.totalRequests} req • ${aiDiagnostics.successfulRequests} ok • Rate-limits: ${aiDiagnostics.rateLimitHits} • Timeouts: ${aiDiagnostics.timeoutHits}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Hubs for Personal Memory Screen & Self-Diagnostic Dashboard
        item {
            GlassCard(glowAccent = jarvisColors.cyanGlow) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Personal Memory & System Diagnostics",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onOpenMemoryScreen,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Memory, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Memory & Tasks")
                        }
                        FilledTonalButton(
                            onClick = onOpenDiagnosticsScreen,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.HealthAndSafety, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Diagnostics")
                        }
                    }
                }
            }
        }

        // Command Learning (Custom Aliases) Card
        item {
            GlassCard(glowAccent = jarvisColors.electricAccent) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = jarvisColors.cyanGlow
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Command Learning (Custom Aliases)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "Teach JARVIS your own Hindi/Hinglish/English phrases mapped to safe built-in actions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = aliasPhraseDraft,
                        onValueChange = { aliasPhraseDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Your custom phrase (e.g. batti jala)") }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Mapped Action:", style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = { showTargetMenu = true }) {
                            Text(selectedAliasTarget.displayLabel)
                        }
                        DropdownMenu(
                            expanded = showTargetMenu,
                            onDismissRequest = { showTargetMenu = false }
                        ) {
                            SafeAliasTarget.entries.forEach { target ->
                                DropdownMenuItem(
                                    text = { Text(target.displayLabel) },
                                    onClick = {
                                        selectedAliasTarget = target
                                        showTargetMenu = false
                                    }
                                )
                            }
                        }
                    }

                    if (selectedAliasTarget.requiresArgument) {
                        OutlinedTextField(
                            value = aliasArgDraft,
                            onValueChange = { aliasArgDraft = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("App name (e.g. YouTube)") }
                        )
                    }

                    Button(
                        onClick = {
                            onAddAlias(
                                aliasPhraseDraft,
                                selectedAliasTarget,
                                aliasArgDraft.takeIf { selectedAliasTarget.requiresArgument }
                            )
                            aliasPhraseDraft = ""
                            aliasArgDraft = ""
                        },
                        enabled = aliasPhraseDraft.isNotBlank() &&
                            (!selectedAliasTarget.requiresArgument || aliasArgDraft.isNotBlank()),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = jarvisColors.electricAccent
                        )
                    ) {
                        Text("Teach JARVIS")
                    }

                    if (aliases.isNotEmpty()) {
                        HorizontalDivider(color = jarvisColors.glassBorder)
                        aliases.forEach { alias ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "\"${alias.phrase}\"",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = alias.target.displayLabel + (alias.argument?.let { " ($it)" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        editingAlias = alias
                                        editPhraseDraft = alias.phrase
                                        editTargetDraft = alias.target
                                        editArgDraft = alias.argument.orEmpty()
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit alias"
                                    )
                                }
                                IconButton(onClick = { onRemoveAlias(alias.id) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Remove alias"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Smart Memory & Notification Privacy Card
        item {
            GlassCard(glowAccent = jarvisColors.cyanGlow) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.PrivacyTip,
                            contentDescription = null,
                            tint = jarvisColors.cyanGlow
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Memory & Privacy Controls",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Hide Sensitive / OTP Notifications", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Automatically masks OTPs, banking alerts, and PINs when summarizing notifications",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.privacyMaskSensitiveNotifications,
                            onCheckedChange = onPrivacyMaskNotifToggle
                        )
                    }
                    OutlinedButton(
                        onClick = onClearMemory,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear Conversation Memory & Activity Logs")
                    }
                }
            }
        }

        // Optional Root / Shizuku Bridge Card
        item {
            GlassCard(glowAccent = StatusRed) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = StatusRed
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Optional Root / Shizuku Bridge",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        text = "Disabled by default. Enable only if you want shell fallback commands (su or rish) when Accessibility Service is off. Requires explicit device root or Shizuku authorization.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    BridgeOptionRow(
                        label = "Disabled (Recommended)",
                        detail = "Use standard Android Accessibility & public APIs only",
                        selected = settings.privilegedBridgeMode == PrivilegedBridgeMode.DISABLED,
                        onSelect = { onBridgeModeSelected(PrivilegedBridgeMode.DISABLED) }
                    )
                    BridgeOptionRow(
                        label = "Shizuku (rish)",
                        detail = if (isRishBinaryPresent) "rish binary detected" else "rish binary not found in standard paths",
                        selected = settings.privilegedBridgeMode == PrivilegedBridgeMode.SHIZUKU_RISH,
                        onSelect = { onBridgeModeSelected(PrivilegedBridgeMode.SHIZUKU_RISH) }
                    )
                    BridgeOptionRow(
                        label = "Root (su)",
                        detail = if (isRootBinaryPresent) "su binary detected" else "su binary not found in standard paths",
                        selected = settings.privilegedBridgeMode == PrivilegedBridgeMode.ROOT_SU,
                        onSelect = { onBridgeModeSelected(PrivilegedBridgeMode.ROOT_SU) }
                    )

                    if (settings.privilegedBridgeMode != PrivilegedBridgeMode.DISABLED) {
                        FilledTonalButton(onClick = onTestBridge) {
                            Text("Test Bridge Connection")
                        }
                    }

                    if (!bridgeStatusMessage.isNullOrBlank()) {
                        Text(
                            text = bridgeStatusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = jarvisColors.cyanGlow
                        )
                    }
                }
            }
        }
    }

    editingAlias?.let { targetAlias ->
        AlertDialog(
            onDismissRequest = { editingAlias = null },
            title = { Text("Edit Custom Command") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editPhraseDraft,
                        onValueChange = { editPhraseDraft = it },
                        singleLine = true,
                        label = { Text("Custom Phrase") }
                    )
                    OutlinedButton(onClick = { showEditTargetMenu = true }) {
                        Text(editTargetDraft.displayLabel)
                    }
                    DropdownMenu(
                        expanded = showEditTargetMenu,
                        onDismissRequest = { showEditTargetMenu = false }
                    ) {
                        SafeAliasTarget.entries.forEach { target ->
                            DropdownMenuItem(
                                text = { Text(target.displayLabel) },
                                onClick = {
                                    editTargetDraft = target
                                    showEditTargetMenu = false
                                }
                            )
                        }
                    }
                    if (editTargetDraft.requiresArgument) {
                        OutlinedTextField(
                            value = editArgDraft,
                            onValueChange = { editArgDraft = it },
                            singleLine = true,
                            label = { Text("App Name") }
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateAlias(
                            targetAlias.id,
                            editPhraseDraft,
                            editTargetDraft,
                            editArgDraft.takeIf { editTargetDraft.requiresArgument }
                        )
                        editingAlias = null
                    },
                    enabled = editPhraseDraft.isNotBlank() &&
                        (!editTargetDraft.requiresArgument || editArgDraft.isNotBlank())
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingAlias = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun BridgeOptionRow(
    label: String,
    detail: String,
    selected: Boolean,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Spacer(modifier = Modifier.width(6.dp))
        Column {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
