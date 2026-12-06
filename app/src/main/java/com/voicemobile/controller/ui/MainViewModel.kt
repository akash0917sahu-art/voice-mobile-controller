package com.voicemobile.controller.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voicemobile.controller.data.AiProvider
import com.voicemobile.controller.data.AppPreferences
import com.voicemobile.controller.data.AppThemeMode
import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.data.UserSettings
import com.voicemobile.controller.domain.model.CommandAlias
import com.voicemobile.controller.domain.model.CommandLogEntry
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.PipelineTrace
import com.voicemobile.controller.domain.model.SafeAliasTarget
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.parser.ConversationManager
import com.voicemobile.controller.domain.parser.VoiceCommandParser
import com.voicemobile.controller.executor.DeviceActionExecutor
import com.voicemobile.controller.executor.DeviceCallState
import com.voicemobile.controller.executor.HttpLlmIntentClassifier
import com.voicemobile.controller.executor.PrivilegedCommandBridge
import com.voicemobile.controller.service.AccessibilityBridge
import com.voicemobile.controller.service.NotificationBridge
import com.voicemobile.controller.service.VoiceForegroundService
import com.voicemobile.controller.voice.ListenerState
import com.voicemobile.controller.voice.TtsFeedbackManager
import com.voicemobile.controller.voice.TtsVoiceOption
import com.voicemobile.controller.voice.VoiceLanguage
import com.voicemobile.controller.voice.VoiceListenerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

data class PermissionStatus(
    val hasMicPermission: Boolean = false,
    val isAccessibilityConnected: Boolean = false,
    val isAccessibilityEnabledInSettings: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val isNotificationAccessEnabled: Boolean = false,
    val hasWriteSettingsPermission: Boolean = false,
    val isBatteryOptimizationIgnored: Boolean = false,
    val isSpeechAvailable: Boolean = true,
    val hasContactsPermission: Boolean = false,
    val hasCallPhonePermission: Boolean = false,
    val hasPhoneStatePermission: Boolean = false
)

data class ConnectedAppsStatus(
    val whatsAppInstalled: Boolean = false,
    val youTubeInstalled: Boolean = false,
    val mapsInstalled: Boolean = false,
    val chromeInstalled: Boolean = false,
    val internetConnected: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val preferences = AppPreferences(appContext)
    private val privilegedBridge = PrivilegedCommandBridge()
    private val actionExecutor = DeviceActionExecutor(appContext, privilegedBridge)
    private val llmClassifier = HttpLlmIntentClassifier(
        providerSelector = { settings.value.aiProvider },
        apiKeyProvider = { settings.value.aiApiKey },
        modelProvider = { settings.value.aiModelName },
        baseUrlProvider = { settings.value.aiBaseUrl },
        enabledProvider = { settings.value.aiBrainEnabled },
        networkChecker = { actionExecutor.isInternetAvailable() }
    )
    private val conversationManager = ConversationManager(
        gateway = actionExecutor,
        aliasStore = preferences,
        llmClient = llmClassifier
    )
    private val logIdCounter = AtomicLong(1L)

    private lateinit var voiceListener: VoiceListenerManager
    private lateinit var ttsManager: TtsFeedbackManager

    val settings: StateFlow<UserSettings> = preferences.settings
    val aliases: StateFlow<List<CommandAlias>> = preferences.aliasesFlow
    val conversationState: StateFlow<ConversationState> = conversationManager.state
    val lastDetectedLanguage: StateFlow<LanguageStyle> = conversationManager.lastDetectedLanguage
    val lastPipelineTrace: StateFlow<PipelineTrace?> = conversationManager.lastPipelineTrace
    val callState: StateFlow<DeviceCallState> = actionExecutor.callStateMonitor.callState

    private val _permissions = MutableStateFlow(PermissionStatus())
    val permissions: StateFlow<PermissionStatus> = _permissions.asStateFlow()

    private val _connectedApps = MutableStateFlow(ConnectedAppsStatus())
    val connectedApps: StateFlow<ConnectedAppsStatus> = _connectedApps.asStateFlow()

    private val _logs = MutableStateFlow<List<CommandLogEntry>>(emptyList())
    val logs: StateFlow<List<CommandLogEntry>> = _logs.asStateFlow()

    private val _lastParsedSummary = MutableStateFlow<String?>(null)
    val lastParsedSummary: StateFlow<String?> = _lastParsedSummary.asStateFlow()

    private val _bridgeStatusMessage = MutableStateFlow<String?>(null)
    val bridgeStatusMessage: StateFlow<String?> = _bridgeStatusMessage.asStateFlow()

    private val _navigateToCommandsTab = MutableStateFlow(false)
    val navigateToCommandsTab: StateFlow<Boolean> = _navigateToCommandsTab.asStateFlow()

    private val _permissionRequestNeeded = MutableStateFlow<String?>(null)
    val permissionRequestNeeded: StateFlow<String?> = _permissionRequestNeeded.asStateFlow()

    private val _aiTestStatus = MutableStateFlow<String?>(null)
    val aiTestStatus: StateFlow<String?> = _aiTestStatus.asStateFlow()

    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking.asStateFlow()

    val listenerState: StateFlow<ListenerState>
    val partialTranscript: StateFlow<String>
    val rmsDb: StateFlow<Float>
    val listenerError: StateFlow<String?>
    val isSpeaking: StateFlow<Boolean>
    val availableTtsVoices: StateFlow<List<TtsVoiceOption>>

    init {
        ttsManager = TtsFeedbackManager(
            context = appContext,
            onSpeechStart = { voiceListener.pauseForTts() },
            onSpeechDone = { voiceListener.resumeAfterTts() }
        )
        voiceListener = VoiceListenerManager(
            context = appContext,
            onTranscriptFinalized = { transcript ->
                processCommand(transcript, fromVoiceInput = true)
            }
        )

        listenerState = voiceListener.state
        partialTranscript = voiceListener.partialText
        rmsDb = voiceListener.rmsDb
        listenerError = voiceListener.errorMessage
        isSpeaking = ttsManager.isSpeaking
        availableTtsVoices = ttsManager.availableVoices

        val initialSettings = settings.value
        voiceListener.setLanguage(initialSettings.language)
        ttsManager.setLanguage(initialSettings.language)
        ttsManager.setEnabled(initialSettings.ttsEnabled)
        ttsManager.setSpeechRate(initialSettings.ttsSpeechRate)
        ttsManager.setSpeechVolume(initialSettings.ttsVolume)
        ttsManager.setPreferredVoiceName(initialSettings.ttsVoiceName)

        observeBridges()
        refreshPermissions()
    }

    private fun observeBridges() {
        viewModelScope.launch {
            AccessibilityBridge.isConnected.collectLatest {
                refreshPermissions()
            }
        }
        viewModelScope.launch {
            NotificationBridge.isConnected.collectLatest {
                refreshPermissions()
            }
        }
        viewModelScope.launch {
            VoiceForegroundService.stopRequested.collectLatest { stopRequested ->
                if (stopRequested) {
                    preferences.setContinuousListenEnabled(false)
                    voiceListener.stopListening()
                }
            }
        }
    }

    fun refreshPermissions() {
        val micGranted = hasPermission(Manifest.permission.RECORD_AUDIO)
        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        val contactsGranted = hasPermission(Manifest.permission.READ_CONTACTS)
        val callGranted = hasPermission(Manifest.permission.CALL_PHONE)
        val phoneStateGranted = hasPermission(Manifest.permission.READ_PHONE_STATE)

        if (phoneStateGranted) {
            actionExecutor.callStateMonitor.startMonitoring()
        }

        val overlayGranted = Settings.canDrawOverlays(appContext)
        val writeSettingsGranted = actionExecutor.isWriteSettingsGranted()
        val notifAccessGranted = actionExecutor.isNotificationAccessEnabled()
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryIgnored = powerManager?.isIgnoringBatteryOptimizations(appContext.packageName) == true

        _permissions.value = PermissionStatus(
            hasMicPermission = micGranted,
            isAccessibilityConnected = AccessibilityBridge.isConnected.value,
            isAccessibilityEnabledInSettings = AccessibilityBridge.isServiceEnabledInSystemSettings(appContext),
            hasOverlayPermission = overlayGranted,
            hasNotificationPermission = notifGranted,
            isNotificationAccessEnabled = notifAccessGranted,
            hasWriteSettingsPermission = writeSettingsGranted,
            isBatteryOptimizationIgnored = batteryIgnored,
            isSpeechAvailable = voiceListener.isAvailable,
            hasContactsPermission = contactsGranted,
            hasCallPhonePermission = callGranted,
            hasPhoneStatePermission = phoneStateGranted
        )

        _connectedApps.value = ConnectedAppsStatus(
            whatsAppInstalled = actionExecutor.isWhatsAppInstalled(),
            youTubeInstalled = actionExecutor.isYouTubeInstalled(),
            mapsInstalled = actionExecutor.isMapsInstalled(),
            chromeInstalled = actionExecutor.isChromeInstalled(),
            internetConnected = actionExecutor.isInternetAvailable()
        )
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            permission
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun toggleListening() {
        refreshPermissions()
        if (!_permissions.value.hasMicPermission) return

        // Interrupt TTS if currently speaking and immediately listen
        if (ttsManager.isSpeaking.value) {
            ttsManager.stop()
            voiceListener.setContinuousMode(settings.value.continuousListenEnabled)
            voiceListener.startListening()
            return
        }

        if (listenerState.value != ListenerState.IDLE) {
            setContinuousListening(false)
            voiceListener.stopListening()
        } else {
            voiceListener.setContinuousMode(settings.value.continuousListenEnabled)
            if (settings.value.continuousListenEnabled) {
                VoiceForegroundService.start(appContext)
            }
            voiceListener.startListening()
        }
    }

    fun stopSpeaking() {
        ttsManager.stop()
    }

    fun setContinuousListening(enabled: Boolean) {
        preferences.setContinuousListenEnabled(enabled)
        voiceListener.setContinuousMode(enabled)

        if (enabled) {
            refreshPermissions()
            if (_permissions.value.hasMicPermission) {
                VoiceForegroundService.start(appContext)
                if (listenerState.value == ListenerState.IDLE && !ttsManager.isSpeaking.value) {
                    voiceListener.startListening()
                }
            }
        } else {
            VoiceForegroundService.stop(appContext)
            if (listenerState.value != ListenerState.IDLE) {
                voiceListener.stopListening()
            }
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        preferences.setWakeWordEnabled(enabled)
        if (enabled && !settings.value.continuousListenEnabled) {
            setContinuousListening(true)
        }
    }

    fun setPrivacyMaskSensitiveNotifications(enabled: Boolean) {
        preferences.setPrivacyMaskSensitiveNotifications(enabled)
    }

    fun setLanguage(language: VoiceLanguage) {
        preferences.setLanguage(language)
        voiceListener.setLanguage(language)
        ttsManager.setLanguage(language)
    }

    fun setTtsEnabled(enabled: Boolean) {
        preferences.setTtsEnabled(enabled)
        ttsManager.setEnabled(enabled)
    }

    fun setTtsSpeechRate(rate: Float) {
        preferences.setTtsSpeechRate(rate)
        ttsManager.setSpeechRate(rate)
    }

    fun setTtsVolume(volume: Float) {
        preferences.setTtsVolume(volume)
        ttsManager.setSpeechVolume(volume)
    }

    fun setTtsVoiceName(voiceName: String?) {
        preferences.setTtsVoiceName(voiceName)
        ttsManager.setPreferredVoiceName(voiceName)
    }

    fun setThemeMode(mode: AppThemeMode) {
        preferences.setThemeMode(mode)
    }

    fun setAiBrainConfig(
        enabled: Boolean,
        provider: AiProvider,
        apiKey: String,
        modelName: String,
        baseUrl: String
    ) {
        preferences.setAiBrainConfig(enabled, provider, apiKey, modelName, baseUrl)
        _aiTestStatus.value = null
    }

    fun testAiBrainConnection() {
        _aiTestStatus.value = "AI कनेक्शन जाँच रहा हूँ (Testing)..."
        viewModelScope.launch {
            val (_, message) = llmClassifier.testConnection()
            _aiTestStatus.value = message
        }
    }

    fun addAlias(phrase: String, target: SafeAliasTarget, argument: String?) {
        val cleanPhrase = phrase.trim()
        if (cleanPhrase.isEmpty()) return
        if (target.requiresArgument && argument.isNullOrBlank()) return
        preferences.addAlias(
            CommandAlias(
                id = UUID.randomUUID().toString(),
                phrase = cleanPhrase,
                target = target,
                argument = argument?.trim()?.takeIf { it.isNotEmpty() }
            )
        )
    }

    fun updateAlias(id: String, phrase: String, target: SafeAliasTarget, argument: String?) {
        preferences.updateAlias(id, phrase, target, argument)
    }

    fun removeAlias(id: String) {
        preferences.removeAlias(id)
    }

    fun setPrivilegedBridgeMode(mode: PrivilegedBridgeMode) {
        preferences.setPrivilegedBridgeMode(mode)
        _bridgeStatusMessage.value = null
    }

    fun testPrivilegedBridge() {
        val mode = settings.value.privilegedBridgeMode
        if (mode == PrivilegedBridgeMode.DISABLED) {
            _bridgeStatusMessage.value = "Bridge is disabled. Select Root or Shizuku first."
            return
        }
        viewModelScope.launch {
            val result = privilegedBridge.testBridge(mode)
            _bridgeStatusMessage.value = result.message
        }
    }

    fun isBridgeBinaryDetected(mode: PrivilegedBridgeMode): Boolean {
        return privilegedBridge.isBinaryLikelyPresent(mode)
    }

    fun consumePermissionRequest() {
        _permissionRequestNeeded.value = null
    }

    fun clearMemory() {
        conversationManager.clearMemory()
        NotificationBridge.clearAllInMemory()
        _logs.value = emptyList()
        _lastParsedSummary.value = null
        ttsManager.stop()
    }

    fun processCommand(rawInput: String, fromVoiceInput: Boolean = false) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        _lastParsedSummary.value = "Analyzing..."

        viewModelScope.launch {
            _isThinking.value = true
            try {
                var announced = false
                val result = conversationManager.handleUtterance(
                    rawTranscript = trimmed,
                    preferredLanguageOverride = settings.value.language.fixedResponseLanguage,
                    privilegedMode = settings.value.privilegedBridgeMode,
                    requireWakeWord = settings.value.wakeWordEnabled,
                    fromVoiceInput = fromVoiceInput,
                    onAnnounce = { announcement, lang ->
                        if (settings.value.ttsEnabled && announcement.isNotBlank()) {
                            announced = true
                            ttsManager.speak(announcement, lang, queueAdd = false)
                        }
                    },
                    onPermissionRequired = { permName ->
                        _permissionRequestNeeded.value = permName
                    }
                )

                if (result.ignored) {
                    return@launch
                }

                val trace = conversationManager.lastPipelineTrace.value
                if (trace?.entities?.intentName == "StopListening") {
                    setContinuousListening(false)
                    voiceListener.stopListening()
                }
                if (trace?.entities?.intentName == "ClearMemory") {
                    _logs.value = emptyList()
                    NotificationBridge.clearAllInMemory()
                }

                val summary = if (trace != null) {
                    "${trace.entities.intentName} (${trace.entities.source}) • [${result.detectedLanguage.name.lowercase()}]"
                } else {
                    "${VoiceCommandParser.describe(VoiceCommand.Unknown(trimmed))} • [${result.detectedLanguage.name.lowercase()}]"
                }
                _lastParsedSummary.value = summary

                val entry = CommandLogEntry(
                    id = logIdCounter.getAndIncrement(),
                    timestampMillis = System.currentTimeMillis(),
                    rawTranscript = trimmed,
                    parsedSummary = summary,
                    success = result.success,
                    resultMessage = result.message,
                    verified = result.verifiedCompletion
                )
                _logs.value = (listOf(entry) + _logs.value).take(60)

                if (settings.value.ttsEnabled && result.spokenFeedback.isNotBlank()) {
                    ttsManager.speak(
                        text = result.spokenFeedback,
                        languageStyle = result.detectedLanguage,
                        queueAdd = announced
                    )
                }
            } finally {
                _isThinking.value = false
            }
        }
    }

    fun consumeCommandsTabNavigation() {
        _navigateToCommandsTab.value = false
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    override fun onCleared() {
        VoiceForegroundService.stop(appContext)
        voiceListener.destroy()
        ttsManager.shutdown()
        actionExecutor.release()
        super.onCleared()
    }
}
