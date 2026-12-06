package com.voicemobile.controller.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class ListenerState {
    IDLE,
    LISTENING,
    PROCESSING
}

/**
 * Reliable Android [SpeechRecognizer] controller on the main looper:
 * - Supports single-shot, continuous listening, and TTS pause/resume coordination
 * - Falls back cleanly if partial results were captured before an OEM empty final result
 * - Recovers from wedged recognizer instances (`ERROR_CLIENT`, `ERROR_RECOGNIZER_BUSY`)
 * - Surfaces clear Hindi/English errors for empty input, timeouts, network, and language issues
 */
class VoiceListenerManager(
    context: Context,
    private val onTranscriptFinalized: (String) -> Unit,
    private val onEmptyOrFailed: (String) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var speechRecognizer: SpeechRecognizer? = null
    private var continuousMode: Boolean = false
    private var pausedForTts: Boolean = false
    private var currentLanguage: VoiceLanguage = VoiceLanguage.AUTO_DETECT
    private var useMinimalIntentFallback: Boolean = false
    private var sessionActive: Boolean = false

    private val _state = MutableStateFlow(ListenerState.IDLE)
    val state: StateFlow<ListenerState> = _state.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _rmsDb = MutableStateFlow(0f)
    val rmsDb: StateFlow<Float> = _rmsDb.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    val isAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    private val restartRunnable = Runnable {
        if (continuousMode && !pausedForTts && _state.value == ListenerState.IDLE) {
            startListeningInternal()
        }
    }

    fun setLanguage(language: VoiceLanguage) {
        currentLanguage = language
        useMinimalIntentFallback = false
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
            startListeningInternal()
        }
    }

    fun stopListening() {
        mainHandler.post {
            continuousMode = false
            pausedForTts = false
            sessionActive = false
            mainHandler.removeCallbacks(restartRunnable)
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
            _state.value = ListenerState.IDLE
            _rmsDb.value = 0f
        }
    }

    fun pauseForTts() {
        mainHandler.post {
            if (!continuousMode && _state.value == ListenerState.IDLE) return@post
            pausedForTts = true
            mainHandler.removeCallbacks(restartRunnable)
            if (_state.value != ListenerState.IDLE) {
                sessionActive = false
                try {
                    speechRecognizer?.cancel()
                } catch (_: Exception) {
                }
                _state.value = ListenerState.IDLE
                _rmsDb.value = 0f
            }
        }
    }

    fun resumeAfterTts() {
        mainHandler.post {
            if (!pausedForTts) return@post
            pausedForTts = false
            if (continuousMode && _state.value == ListenerState.IDLE) {
                scheduleRestart(350L)
            }
        }
    }

    fun destroy() {
        mainHandler.post {
            continuousMode = false
            sessionActive = false
            mainHandler.removeCallbacks(restartRunnable)
            releaseRecognizer()
            _state.value = ListenerState.IDLE
        }
    }

    private fun releaseRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    private fun buildRecognizerIntent(): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            val tag = if (useMinimalIntentFallback) {
                Locale.getDefault().toLanguageTag()
            } else {
                currentLanguage.speechTag
            }
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
            if (!useMinimalIntentFallback &&
                (currentLanguage == VoiceLanguage.AUTO_DETECT || currentLanguage == VoiceLanguage.HINGLISH)
            ) {
                putExtra(
                    "android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES",
                    arrayOf("hi-IN", "en-IN", "en-US")
                )
            }
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
        }
    }

    private fun startListeningInternal() {
        if (!isAvailable) {
            val msg = "स्पीच रिकग्निशन सेवा इस फ़ोन में उपलब्ध नहीं है (SpeechRecognizer unavailable)."
            _errorMessage.value = msg
            _state.value = ListenerState.IDLE
            continuousMode = false
            onEmptyOrFailed(msg)
            return
        }

        mainHandler.removeCallbacks(restartRunnable)
        // Cancel any lingering session before starting cleanly
        if (sessionActive) {
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
        }
        ensureRecognizer()

        try {
            _partialText.value = ""
            sessionActive = true
            _state.value = ListenerState.LISTENING
            speechRecognizer?.startListening(buildRecognizerIntent())
        } catch (_: SecurityException) {
            sessionActive = false
            val msg = "माइक्रोफ़ोन अनुमति आवश्यक है (Microphone permission required)."
            _errorMessage.value = msg
            _state.value = ListenerState.IDLE
            continuousMode = false
            onEmptyOrFailed(msg)
        } catch (e: Exception) {
            sessionActive = false
            releaseRecognizer()
            val msg = e.message ?: "स्पीच रिकग्नाइज़र शुरू नहीं हो सका (Failed to start recognizer)."
            _errorMessage.value = msg
            _state.value = ListenerState.IDLE
            if (continuousMode) scheduleRestart(1200L) else onEmptyOrFailed(msg)
        }
    }

    private fun ensureRecognizer() {
        if (speechRecognizer != null) return
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _errorMessage.value = null
                    _state.value = ListenerState.LISTENING
                }

                override fun onBeginningOfSpeech() {
                    _state.value = ListenerState.LISTENING
                }

                override fun onRmsChanged(rmsdB: Float) {
                    _rmsDb.value = rmsdB.coerceIn(0f, 12f)
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _state.value = ListenerState.PROCESSING
                    _rmsDb.value = 0f
                }

                override fun onError(error: Int) {
                    sessionActive = false
                    _state.value = ListenerState.IDLE
                    _rmsDb.value = 0f

                    // Recover valid partial result if Android STT emitted partial text right before NO_MATCH
                    val salvagedPartial = _partialText.value.trim()
                    if ((error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                        salvagedPartial.isNotEmpty()
                    ) {
                        _partialText.value = ""
                        onTranscriptFinalized(salvagedPartial)
                        if (continuousMode && !pausedForTts) {
                            scheduleRestart(550L)
                        }
                        return
                    }

                    // Auto-retry once with minimal intent if language extra failed on this OEM
                    if (!useMinimalIntentFallback &&
                        (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                            error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
                    ) {
                        useMinimalIntentFallback = true
                        releaseRecognizer()
                        mainHandler.postDelayed({ startListeningInternal() }, 200L)
                        return
                    }

                    // Recreate wedged recognizer cleanly
                    if (error == SpeechRecognizer.ERROR_CLIENT ||
                        error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                        error == SpeechRecognizer.ERROR_AUDIO
                    ) {
                        releaseRecognizer()
                    }

                    val fatal = error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                    val transientNoMatch = error == SpeechRecognizer.ERROR_NO_MATCH ||
                        error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT

                    val mapped = mapErrorMessage(error)
                    if (!continuousMode || !transientNoMatch) {
                        _errorMessage.value = mapped
                    }

                    if (!continuousMode && !pausedForTts) {
                        onEmptyOrFailed(mapped)
                    }

                    if (fatal) {
                        continuousMode = false
                        return
                    }

                    if (continuousMode && !pausedForTts) {
                        val delay = when (error) {
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1100L
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 1400L
                            else -> 800L
                        }
                        scheduleRestart(delay)
                    }
                }

                override fun onResults(results: Bundle?) {
                    sessionActive = false
                    _state.value = ListenerState.IDLE
                    _rmsDb.value = 0f
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                        .ifEmpty { _partialText.value.trim() }

                    _partialText.value = best
                    if (best.isNotEmpty()) {
                        onTranscriptFinalized(best)
                    } else if (!continuousMode && !pausedForTts) {
                        val emptyMsg = "कोई आवाज़ पहचान में नहीं आई, कृपया दोबारा बोलें (Empty voice input)."
                        _errorMessage.value = emptyMsg
                        onEmptyOrFailed(emptyMsg)
                    }

                    if (continuousMode && !pausedForTts) {
                        scheduleRestart(550L)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotEmpty()) {
                        _partialText.value = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    private fun mapErrorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO ->
            "ऑडियो रिकॉर्डिंग त्रुटि (Audio recording error)"
        SpeechRecognizer.ERROR_CLIENT ->
            "स्पीच सिस्टम रीसेट हो रहा है, कृपया पुनः बोलें (Speech client error)"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "माइक्रोफ़ोन अनुमति नहीं मिली (Microphone permission denied)"
        SpeechRecognizer.ERROR_NETWORK ->
            "इंटरनेट त्रुटि: स्पीच रिकग्निशन के लिए नेटवर्क आवश्यक है (Network error)"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "नेटवर्क टाइमआउट त्रुटि, कृपया कनेक्शन जाँचें (Network timeout)"
        SpeechRecognizer.ERROR_NO_MATCH ->
            "आवाज़ स्पष्ट समझ नहीं आई, कृपया दोबारा बोलें (Speech not matched)"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "कोई आवाज़ सुनाई नहीं दी, माइक टैप कर फिर से बोलें (Speech timeout)"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            "स्पीच रिकग्नाइज़र व्यस्त था, फिर से प्रयास करें (Recognizer busy)"
        SpeechRecognizer.ERROR_SERVER ->
            "स्पीच सर्वर त्रुटि (Speech server error)"
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ->
            "चयनित भाषा समर्थित नहीं है (Language not supported)"
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "चयनित भाषा पैक उपलब्ध नहीं है (Language pack unavailable)"
        else -> "आवाज़ पहचानने में त्रुटि ($error)"
    }
}
