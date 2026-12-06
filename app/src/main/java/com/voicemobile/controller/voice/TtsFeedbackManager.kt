package com.voicemobile.controller.voice

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.parser.DevanagariTransliterator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Collections
import java.util.Locale
import java.util.UUID

data class TtsVoiceOption(
    val name: String,
    val label: String,
    val localeTag: String
)

/**
 * Reliable multilingual Text-to-Speech manager:
 * - Queues early calls received before [onInit] completes so startup responses aren't lost
 * - Detects whether Hindi (`hi-IN`) TTS is actually supported on the phone; when missing,
 *   transliterates Devanagari text cleanly so English/Indian voices speak it audibly instead of staying silent
 * - Guards against stuck speaking locks via an automatic safety watchdog
 */
class TtsFeedbackManager(
    context: Context,
    private val onSpeechStart: () -> Unit = {},
    private val onSpeechDone: () -> Unit = {}
) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isReady = false
    private var hindiVoiceSupported = false
    private var enabled = true
    private var speechRate = 1.0f
    private var speechPitch = 1.0f
    private var speechVolume = 1.0f
    private var preferredVoiceName: String? = null
    private var defaultEnglishLocale: Locale = Locale("en", "IN")

    private var pendingInitSpeak: Triple<String, LanguageStyle, Boolean>? = null
    private var lastSpokenText: String? = null
    private var lastSpokenAtMillis: Long = 0L
    private val pendingUtteranceIds: MutableSet<String> =
        Collections.synchronizedSet(mutableSetOf())

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

    private val _ttsStatus = MutableStateFlow("Initializing TTS...")
    val ttsStatus: StateFlow<String> = _ttsStatus.asStateFlow()

    private val watchdogRunnable = Runnable {
        if (_isSpeaking.value) {
            pendingUtteranceIds.clear()
            _isSpeaking.value = false
            onSpeechDone()
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isReady = true
            tts?.setPitch(speechPitch)
            tts?.setSpeechRate(speechRate)
            loadAvailableVoices()

            val hindiAvail = try {
                tts?.isLanguageAvailable(Locale("hi", "IN")) ?: TextToSpeech.LANG_NOT_SUPPORTED
            } catch (_: Exception) {
                TextToSpeech.LANG_NOT_SUPPORTED
            }
            hindiVoiceSupported = hindiAvail >= TextToSpeech.LANG_AVAILABLE

            _ttsStatus.value = if (hindiVoiceSupported) {
                "Ready (Hindi + English)"
            } else {
                "Ready (English / Hinglish fallback)"
            }

            selectBestVoiceFor(Locale("hi", "IN"))
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    val wasIdle = !_isSpeaking.value
                    _isSpeaking.value = true
                    if (wasIdle) {
                        onSpeechStart()
                    }
                }

                override fun onDone(utteranceId: String?) {
                    handleUtteranceFinished(utteranceId)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    handleUtteranceFinished(utteranceId)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    _ttsStatus.value = "TTS playback error ($errorCode)"
                    handleUtteranceFinished(utteranceId)
                }
            })

            pendingInitSpeak?.let { (text, style, queueAdd) ->
                pendingInitSpeak = null
                speak(text, style, queueAdd)
            }
        } else {
            isReady = false
            _ttsStatus.value = "TTS Init Failed (status=$status)"
        }
    }

    private fun loadAvailableVoices() {
        val voices = try {
            tts?.voices
        } catch (_: Exception) {
            null
        }.orEmpty()

        val curated = voices
            .filter { v ->
                val lang = v.locale.language.lowercase(Locale.ROOT)
                (lang == "hi" || lang == "en") && !v.isNetworkConnectionRequired
            }
            .sortedWith(compareBy<Voice> { it.locale.language }.thenByDescending { it.quality })
            .distinctBy { it.name }
            .take(18)
            .map { v ->
                val langTag = v.locale.toLanguageTag()
                val shortId = v.name.substringAfterLast('#').substringAfterLast('-').take(12)
                TtsVoiceOption(
                    name = v.name,
                    label = "${v.locale.displayLanguage} ($langTag) • $shortId",
                    localeTag = langTag
                )
            }
        _availableVoices.value = curated
    }

    private fun handleUtteranceFinished(utteranceId: String?) {
        if (utteranceId != null) {
            pendingUtteranceIds.remove(utteranceId)
        } else {
            pendingUtteranceIds.clear()
        }
        if (pendingUtteranceIds.isEmpty()) {
            mainHandler.removeCallbacks(watchdogRunnable)
            _isSpeaking.value = false
            onSpeechDone()
        }
    }

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
        if (!enabled) {
            stop()
            _ttsStatus.value = "Muted by user"
        } else if (isReady) {
            _ttsStatus.value = if (hindiVoiceSupported) "Ready (Hindi + English)" else "Ready (English fallback)"
        }
    }

    fun setSpeechRate(rate: Float) {
        speechRate = rate.coerceIn(0.75f, 1.5f)
        if (isReady) {
            tts?.setSpeechRate(speechRate)
        }
    }

    fun setSpeechPitch(pitch: Float) {
        speechPitch = pitch.coerceIn(0.75f, 1.35f)
        if (isReady) {
            tts?.setPitch(speechPitch)
        }
    }

    fun setSpeechVolume(volume: Float) {
        speechVolume = volume.coerceIn(0.2f, 1.0f)
    }

    fun setPreferredVoiceName(voiceName: String?) {
        preferredVoiceName = voiceName?.trim()?.takeIf { it.isNotEmpty() }
        if (isReady && preferredVoiceName != null) {
            selectBestVoiceFor(defaultEnglishLocale)
        }
    }

    fun setLanguage(language: VoiceLanguage) {
        if (language == VoiceLanguage.ENGLISH_US) {
            defaultEnglishLocale = Locale.US
        } else if (language == VoiceLanguage.ENGLISH_IN) {
            defaultEnglishLocale = Locale("en", "IN")
        }
        if (isReady) {
            selectBestVoiceFor(language.ttsLocale)
        }
    }

    fun speak(
        text: String,
        languageStyle: LanguageStyle = LanguageStyle.HINGLISH,
        queueAdd: Boolean = false
    ) {
        val clean = text.trim()
        if (!enabled || clean.isEmpty()) return

        if (!isReady) {
            pendingInitSpeak = Triple(clean, languageStyle, queueAdd)
            return
        }

        val now = System.currentTimeMillis()
        if (!queueAdd && clean == lastSpokenText && (now - lastSpokenAtMillis) < 2200L) {
            return
        }
        lastSpokenText = clean
        lastSpokenAtMillis = now

        val targetLocale = when (languageStyle) {
            LanguageStyle.HINDI, LanguageStyle.HINGLISH -> Locale("hi", "IN")
            LanguageStyle.ENGLISH -> defaultEnglishLocale
        }
        val usingHindi = selectBestVoiceFor(targetLocale)
        tts?.setPitch(speechPitch)
        tts?.setSpeechRate(speechRate)

        val speakableText = if (!usingHindi && DevanagariTransliterator.containsDevanagari(clean)) {
            transliterateForEnglishVoice(clean)
        } else {
            clean
        }

        if (!queueAdd) {
            pendingUtteranceIds.clear()
        }

        val utteranceId = UUID.randomUUID().toString()
        pendingUtteranceIds.add(utteranceId)

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, speechVolume)
        }
        val mode = if (queueAdd) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
        val res = tts?.speak(speakableText, mode, params, utteranceId) ?: TextToSpeech.ERROR
        if (res == TextToSpeech.ERROR) {
            pendingUtteranceIds.remove(utteranceId)
            _ttsStatus.value = "TTS speak failed"
            _isSpeaking.value = false
            onSpeechDone()
        } else {
            // Schedule safety watchdog proportional to utterance length (min 8s, max 30s)
            mainHandler.removeCallbacks(watchdogRunnable)
            val watchdogMs = ((speakableText.length * 140L).coerceIn(8_000L, 30_000L))
            mainHandler.postDelayed(watchdogRunnable, watchdogMs)
        }
    }

    private fun transliterateForEnglishVoice(text: String): String {
        return DevanagariTransliterator.transliterate(text)
            .replace("sar", "sir", ignoreCase = true)
            .replace("haia", "hai", ignoreCase = true)
            .replace("hooa", "hoon", ignoreCase = true)
            .replace("khol", "khol", ignoreCase = true)
            .replace("।", ".")
    }

    fun stop() {
        mainHandler.removeCallbacks(watchdogRunnable)
        val wasSpeaking = _isSpeaking.value
        pendingUtteranceIds.clear()
        tts?.stop()
        _isSpeaking.value = false
        if (wasSpeaking) {
            onSpeechDone()
        }
    }

    fun shutdown() {
        mainHandler.removeCallbacks(watchdogRunnable)
        pendingUtteranceIds.clear()
        tts?.stop()
        tts?.shutdown()
        tts = null
        isReady = false
        _isSpeaking.value = false
    }

    /**
     * Returns true if a Hindi voice was actually selected/configured on the engine.
     */
    private fun selectBestVoiceFor(locale: Locale): Boolean {
        val engine = tts ?: return false
        val voices = try {
            engine.voices
        } catch (_: Exception) {
            null
        }

        if (!voices.isNullOrEmpty()) {
            val chosenName = preferredVoiceName
            if (chosenName != null) {
                val explicit = voices.firstOrNull { it.name == chosenName }
                if (explicit != null && explicit.locale.language.equals(locale.language, ignoreCase = true)) {
                    engine.voice = explicit
                    return explicit.locale.language.equals("hi", ignoreCase = true)
                }
            }

            val matching = voices.filter { v ->
                v.locale.language.equals(locale.language, ignoreCase = true) &&
                    (locale.country.isEmpty() || v.locale.country.equals(locale.country, ignoreCase = true)) &&
                    !v.isNetworkConnectionRequired
            }.ifEmpty {
                voices.filter { v ->
                    v.locale.language.equals(locale.language, ignoreCase = true) &&
                        !v.isNetworkConnectionRequired
                }
            }.ifEmpty {
                voices.filter { v ->
                    v.locale.language.equals(locale.language, ignoreCase = true)
                }
            }

            val bestVoice = matching.maxByOrNull { voiceScore(it) }
            if (bestVoice != null) {
                engine.voice = bestVoice
                return bestVoice.locale.language.equals("hi", ignoreCase = true)
            }
        }

        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            val fallback = if (locale.language == "hi") Locale("en", "IN") else Locale.US
            val fbRes = engine.setLanguage(fallback)
            if (fbRes == TextToSpeech.LANG_MISSING_DATA || fbRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.US)
            }
            return false
        }
        return locale.language.equals("hi", ignoreCase = true)
    }

    private fun voiceScore(voice: Voice): Int {
        var score = voice.quality
        if (voice.latency <= Voice.LATENCY_NORMAL) score += 50
        return score
    }
}
