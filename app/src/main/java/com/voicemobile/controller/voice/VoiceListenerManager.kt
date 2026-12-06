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

enum class ListenerState {
    IDLE,
    LISTENING,
    PROCESSING
}

/**
 * Manages Android [SpeechRecognizer] on the main looper with support for
 * single-shot and continuous listening, live RMS metering, and TTS pause coordination.
 */
class VoiceListenerManager(
    private val context: Context,
    private val onTranscriptFinalized: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var speechRecognizer: SpeechRecognizer? = null
    private var continuousMode: Boolean = false
    private var pausedForTts: Boolean = false
    private var currentLanguage: VoiceLanguage = VoiceLanguage.AUTO_DETECT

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
                scheduleRestart(250L)
            }
        }
    }

    fun destroy() {
        mainHandler.post {
            continuousMode = false
            mainHandler.removeCallbacks(restartRunnable)
            try {
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
            speechRecognizer = null
            _state.value = ListenerState.IDLE
        }
    }

    private fun startListeningInternal() {
        if (!isAvailable) {
            _errorMessage.value = "Speech recognition service is not available on this device."
            _state.value = ListenerState.IDLE
            continuousMode = false
            return
        }

        mainHandler.removeCallbacks(restartRunnable)
        ensureRecognizer()

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, currentLanguage.speechTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, currentLanguage.speechTag)
            if (currentLanguage == VoiceLanguage.AUTO_DETECT || currentLanguage == VoiceLanguage.HINGLISH) {
                putExtra(
                    "android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES",
                    arrayOf("hi-IN", "en-IN", "en-US")
                )
            }
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
        }

        try {
            _partialText.value = ""
            _state.value = ListenerState.LISTENING
            speechRecognizer?.startListening(intent)
        } catch (e: SecurityException) {
            _errorMessage.value = "Microphone permission is required."
            _state.value = ListenerState.IDLE
            continuousMode = false
        } catch (e: Exception) {
            _errorMessage.value = e.message ?: "Failed to start speech recognizer."
            _state.value = ListenerState.IDLE
            if (continuousMode) scheduleRestart(1200L)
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
                    _state.value = ListenerState.IDLE
                    _rmsDb.value = 0f

                    val fatal = error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                    val transientNoMatch = error == SpeechRecognizer.ERROR_NO_MATCH ||
                        error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT

                    if (!transientNoMatch) {
                        _errorMessage.value = mapErrorMessage(error)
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
                            else -> 700L
                        }
                        scheduleRestart(delay)
                    }
                }

                override fun onResults(results: Bundle?) {
                    _state.value = ListenerState.IDLE
                    _rmsDb.value = 0f
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    _partialText.value = best
                    if (best.isNotEmpty()) {
                        onTranscriptFinalized(best)
                    }
                    if (continuousMode && !pausedForTts) {
                        scheduleRestart(450L)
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
            "स्पीच सिस्टम त्रुटि, कृपया पुनः प्रयास करें (Speech client error)"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "माइक्रोफ़ोन अनुमति नहीं मिली (Microphone permission denied)"
        SpeechRecognizer.ERROR_NETWORK ->
            "इंटरनेट त्रुटि: स्पीच रिकग्निशन के लिए नेटवर्क आवश्यक है (Network error)"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "नेटवर्क टाइमआउट त्रुटि, कृपया कनेक्शन जाँचें (Network timeout)"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            "स्पीच रिकग्नाइज़र व्यस्त है, कृपया एक क्षण रुकें (Recognizer busy)"
        SpeechRecognizer.ERROR_SERVER ->
            "स्पीच सर्वर त्रुटि (Speech server error)"
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ->
            "चयनित भाषा समर्थित नहीं है (Language not supported)"
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "चयनित भाषा पैक उपलब्ध नहीं है (Language pack unavailable)"
        else -> "आवाज़ पहचानने में त्रुटि ($error)"
    }
}
