package com.voicemobile.controller.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ListenerState {
    IDLE,
    LISTENING,
    PROCESSING
}

/**
 * Hardened Android [SpeechRecognizer] engine running strictly on the main looper:
 * - Pre-checks RECORD_AUDIO permission & active RecognitionService availability
 * - Uses strict session tokens so stale Binder callbacks from torn-down sessions
 *   can never fire delayed ERROR_CLIENT events into newer states
 * - Always tears down and recreates SpeechRecognizer cleanly with a short unbind
 *   cooldown instead of reusing wedged instances
 * - Supports Hindi, English, and Hinglish + WebView/OEM minimal intent fallback
 * - Separates technical voice errors from normal user command history and prevents loops
 */
class VoiceListenerManager(
    context: Context,
    private val onTranscriptFinalized: (String) -> Unit,
    private val onVoiceError: (VoiceErrorReport) -> Unit = {},
    private val onPermissionRequired: () -> Unit = {},
    private val onContinuousModeStopped: (String?) -> Unit = {},
    private val isInternetAvailable: () -> Boolean = { checkConnectivity(context.applicationContext) }
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateMachine = VoiceSessionStateMachine()

    private var speechRecognizer: SpeechRecognizer? = null
    private var continuousMode: Boolean = false
    private var pausedForTts: Boolean = false
    private var currentLanguage: VoiceLanguage = VoiceLanguage.AUTO_DETECT
    private var needsUnbindCooldown: Boolean = false
    private var pendingStartRunnable: Runnable? = null

    private val _state = MutableStateFlow(ListenerState.IDLE)
    val state: StateFlow<ListenerState> = _state.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _rmsDb = MutableStateFlow(0f)
    val rmsDb: StateFlow<Float> = _rmsDb.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    val isAvailable: Boolean
        get() = checkRecognitionServiceAvailable()

    private val restartRunnable = Runnable {
        if (continuousMode && !pausedForTts && speechRecognizer == null) {
            val token = stateMachine.beginInternalRestart()
            prepareAndStartRecognizer(token)
        }
    }

    fun setLanguage(language: VoiceLanguage) {
        currentLanguage = language
        stateMachine.minimalFallbackPreferred = false
    }

    fun setContinuousMode(enabled: Boolean) {
        continuousMode = enabled
        if (!enabled) {
            mainHandler.removeCallbacks(restartRunnable)
        }
    }

    fun startListening() {
        mainHandler.post {
            _errorMessage.value = null
            pausedForTts = false
            if (!hasMicPermission()) {
                handlePermissionMissing()
                return@post
            }
            if (!checkRecognitionServiceAvailable()) {
                handleServiceUnavailable()
                return@post
            }
            val token = stateMachine.beginUserStartAttempt() ?: return@post
            prepareAndStartRecognizer(token)
        }
    }

    fun stopListening() {
        mainHandler.post {
            continuousMode = false
            pausedForTts = false
            stateMachine.invalidateSession()
            cancelScheduledStartAndRestart()
            releaseRecognizer()
            _state.value = ListenerState.IDLE
            _rmsDb.value = 0f
        }
    }

    fun pauseForTts() {
        mainHandler.post {
            if (!continuousMode && _state.value == ListenerState.IDLE) return@post
            pausedForTts = true
            stateMachine.invalidateSession()
            cancelScheduledStartAndRestart()
            if (_state.value != ListenerState.IDLE || speechRecognizer != null) {
                releaseRecognizer()
                _state.value = ListenerState.IDLE
                _rmsDb.value = 0f
            }
        }
    }

    fun resumeAfterTts() {
        mainHandler.post {
            if (!pausedForTts) return@post
            pausedForTts = false
            if (continuousMode && speechRecognizer == null) {
                _state.value = ListenerState.LISTENING
                scheduleRestart(450L)
            }
        }
    }

    fun destroy() {
        mainHandler.post {
            continuousMode = false
            pausedForTts = false
            stateMachine.invalidateSession()
            cancelScheduledStartAndRestart()
            releaseRecognizer()
            _state.value = ListenerState.IDLE
        }
    }

    private fun cancelScheduledStartAndRestart() {
        mainHandler.removeCallbacks(restartRunnable)
        pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingStartRunnable = null
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkRecognitionServiceAvailable(): Boolean {
        if (SpeechRecognizer.isRecognitionAvailable(appContext)) return true
        val services = appContext.packageManager.queryIntentServices(
            Intent(RecognitionService.SERVICE_INTERFACE),
            0
        )
        if (services.isNotEmpty()) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        ) {
            return true
        }
        return false
    }

    private fun handlePermissionMissing() {
        val wasContinuous = continuousMode
        continuousMode = false
        stateMachine.invalidateSession()
        cancelScheduledStartAndRestart()
        releaseRecognizer()
        _state.value = ListenerState.IDLE
        _rmsDb.value = 0f
        val report = stateMachine.buildPermissionDeniedReport()
        _errorMessage.value = report.message
        if (wasContinuous) onContinuousModeStopped(report.message)
        onPermissionRequired()
        onVoiceError(report)
    }

    private fun handleServiceUnavailable() {
        val wasContinuous = continuousMode
        continuousMode = false
        stateMachine.invalidateSession()
        cancelScheduledStartAndRestart()
        releaseRecognizer()
        _state.value = ListenerState.IDLE
        _rmsDb.value = 0f
        val report = stateMachine.buildServiceUnavailableReport()
        _errorMessage.value = report.message
        if (wasContinuous) onContinuousModeStopped(report.message)
        onVoiceError(report)
    }

    private fun releaseRecognizer() {
        val existing = speechRecognizer ?: return
        speechRecognizer = null
        needsUnbindCooldown = true
        try {
            existing.destroy()
        } catch (_: Exception) {
        }
    }

    private fun buildRecognizerIntent(): Intent {
        val minimal = stateMachine.minimalFallbackPreferred
        val tag = stateMachine.selectRecognitionTag(currentLanguage, minimal)
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            if (!minimal) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
                if (currentLanguage == VoiceLanguage.AUTO_DETECT || currentLanguage == VoiceLanguage.HINGLISH) {
                    putExtra(
                        "android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES",
                        arrayOf("hi-IN", "en-IN", "en-US")
                    )
                }
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 3000L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            }
        }
    }

    private fun prepareAndStartRecognizer(token: Long, extraCooldownMs: Long = 0L) {
        cancelScheduledStartAndRestart()

        // Always tear down any prior recognizer cleanly so we never reuse a wedged binder
        val hadActive = speechRecognizer != null
        if (hadActive) {
            releaseRecognizer()
        }

        val delayMs = maxOf(extraCooldownMs, if (needsUnbindCooldown) 160L else 0L)
        if (delayMs > 0L) {
            // Stay visually in LISTENING rather than flashing PROCESSING during quick unbind settle
            _state.value = ListenerState.LISTENING
            val runnable = Runnable {
                pendingStartRunnable = null
                if (stateMachine.isTokenActive(token)) {
                    createAndStartInternal(token)
                }
            }
            pendingStartRunnable = runnable
            mainHandler.postDelayed(runnable, delayMs)
        } else {
            createAndStartInternal(token)
        }
    }

    private fun createRecognizerInstance(): SpeechRecognizer {
        val online = isInternetAvailable()
        if (!online &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        ) {
            return SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
        }
        return SpeechRecognizer.createSpeechRecognizer(appContext)
    }

    private fun createAndStartInternal(token: Long) {
        if (!stateMachine.isTokenActive(token)) return
        if (!hasMicPermission()) {
            handlePermissionMissing()
            return
        }
        if (!checkRecognitionServiceAvailable()) {
            handleServiceUnavailable()
            return
        }

        needsUnbindCooldown = false
        try {
            val recognizer = createRecognizerInstance()
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(createListener(token))
            _partialText.value = ""
            _state.value = ListenerState.LISTENING
            recognizer.startListening(buildRecognizerIntent())
        } catch (_: SecurityException) {
            handlePermissionMissing()
        } catch (e: Exception) {
            releaseRecognizer()
            _state.value = ListenerState.IDLE
            _rmsDb.value = 0f
            val report = VoiceErrorReport(
                category = VoiceErrorCategory.CLIENT_RESET,
                errorCode = VoiceSessionStateMachine.ERR_CLIENT,
                title = "Speech Initialization Failed",
                message = e.message ?: "स्पीच इंजन शुरू नहीं हो सका, कृपया दोबारा माइक दबाएँ।",
                suggestion = "Verify Microphone permission & Google Speech Services are enabled.",
                isFatal = false
            )
            if (stateMachine.canAutoRecoverSingleShot(report.category) && !continuousMode) {
                val retryToken = stateMachine.beginInternalRestart()
                prepareAndStartRecognizer(retryToken, extraCooldownMs = 300L)
                return
            }
            _errorMessage.value = report.message
            onVoiceError(report)
        }
    }

    private fun createListener(token: Long): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (!stateMachine.isTokenActive(token)) return
            stateMachine.onReadyForSpeech()
            _errorMessage.value = null
            _state.value = ListenerState.LISTENING
        }

        override fun onBeginningOfSpeech() {
            if (!stateMachine.isTokenActive(token)) return
            _state.value = ListenerState.LISTENING
        }

        override fun onRmsChanged(rmsdB: Float) {
            if (!stateMachine.isTokenActive(token)) return
            _rmsDb.value = rmsdB.coerceIn(0f, 12f)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            if (!stateMachine.isTokenActive(token)) return
            _state.value = ListenerState.PROCESSING
            _rmsDb.value = 0f
        }

        override fun onError(error: Int) {
            // Critically ignore delayed binder callbacks from previous cancelled/destroyed sessions
            if (!stateMachine.isTokenActive(token)) return

            stateMachine.invalidateSession()
            releaseRecognizer()
            _rmsDb.value = 0f

            // Salvage partial transcript ONLY on silence/no-match if meaningful words were already heard
            val salvagedPartial = _partialText.value.trim()
            if ((error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                salvagedPartial.isNotEmpty()
            ) {
                _partialText.value = ""
                if (stateMachine.acceptTranscript(salvagedPartial)) {
                    stateMachine.onSuccessfulResult()
                    onTranscriptFinalized(salvagedPartial)
                }
                if (continuousMode && !pausedForTts) {
                    _state.value = ListenerState.LISTENING
                    scheduleRestart(550L)
                } else {
                    _state.value = ListenerState.IDLE
                }
                return
            }

            val online = isInternetAvailable()
            val report = stateMachine.classifySpeechError(error, online)

            // Silent single-shot auto-recovery once for recoverable CLIENT/BUSY/LANGUAGE init glitches
            if (!continuousMode && !pausedForTts && stateMachine.canAutoRecoverSingleShot(report.category)) {
                val retryToken = stateMachine.beginInternalRestart()
                prepareAndStartRecognizer(retryToken, extraCooldownMs = 300L)
                return
            }

            if (report.isFatal) {
                val wasContinuous = continuousMode
                continuousMode = false
                _state.value = ListenerState.IDLE
                _errorMessage.value = report.message
                if (wasContinuous) onContinuousModeStopped(report.message)
                if (report.category == VoiceErrorCategory.PERMISSION) {
                    onPermissionRequired()
                }
                onVoiceError(report)
                return
            }

            if (!continuousMode) {
                if (!pausedForTts) {
                    _state.value = ListenerState.IDLE
                    _errorMessage.value = report.message
                    onVoiceError(report)
                }
                return
            }

            // Continuous mode: enforce anti-loop backoff and offline/cap guards
            if (pausedForTts) return
            val backoffMs = stateMachine.nextContinuousRestartDelayMs(report.category, online)
            if (backoffMs == null) {
                continuousMode = false
                _state.value = ListenerState.IDLE
                _errorMessage.value = report.message
                onContinuousModeStopped(report.message)
                onVoiceError(report)
            } else {
                // Keep UI smoothly in LISTENING during scheduled continuous re-arm instead of flashing STANDBY
                _state.value = ListenerState.LISTENING
                if (report.category != VoiceErrorCategory.NO_MATCH &&
                    report.category != VoiceErrorCategory.TIMEOUT
                ) {
                    _errorMessage.value = report.message
                    onVoiceError(report)
                }
                scheduleRestart(backoffMs)
            }
        }

        override fun onResults(results: Bundle?) {
            if (!stateMachine.isTokenActive(token)) return

            stateMachine.invalidateSession()
            releaseRecognizer()
            _rmsDb.value = 0f

            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty()
                .ifEmpty { _partialText.value.trim() }

            _partialText.value = best
            if (best.isNotBlank()) {
                if (stateMachine.acceptTranscript(best)) {
                    stateMachine.onSuccessfulResult()
                    onTranscriptFinalized(best)
                }
            } else if (!continuousMode && !pausedForTts) {
                val emptyReport = stateMachine.buildEmptyResultReport()
                _errorMessage.value = emptyReport.message
                onVoiceError(emptyReport)
            }

            if (continuousMode && !pausedForTts) {
                _state.value = ListenerState.LISTENING
                scheduleRestart(550L)
            } else {
                _state.value = ListenerState.IDLE
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!stateMachine.isTokenActive(token)) return
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull()?.trim().orEmpty()
            if (partial.isNotEmpty()) {
                _partialText.value = partial
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    companion object {
        fun checkConnectivity(context: Context): Boolean {
            return try {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return false
                val network = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(network) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            } catch (_: Exception) {
                false
            }
        }
    }
}
