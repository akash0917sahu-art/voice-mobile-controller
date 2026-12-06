package com.voicemobile.controller.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.voicemobile.controller.domain.model.LanguageStyle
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
 * Natural multilingual Text-to-Speech manager supporting:
 * - Auto-best offline voice selection or user-chosen voice ([setPreferredVoiceName])
 * - Adjustable speed & volume
 * - Safe interrupt via [stop] and TTS/mic pause coordination
 * - Duplicate utterance guard
 */
class TtsFeedbackManager(
    context: Context,
    private val onSpeechStart: () -> Unit = {},
    private val onSpeechDone: () -> Unit = {}
) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var isReady = false
    private var enabled = true
    private var speechRate = 1.0f
    private var speechPitch = 1.0f
    private var speechVolume = 1.0f
    private var preferredVoiceName: String? = null
    private var defaultEnglishLocale: Locale = Locale("en", "IN")

    private var lastSpokenText: String? = null
    private var lastSpokenAtMillis: Long = 0L
    private val pendingUtteranceIds: MutableSet<String> =
        Collections.synchronizedSet(mutableSetOf())

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isReady = true
            tts?.setPitch(speechPitch)
            tts?.setSpeechRate(speechRate)
            loadAvailableVoices()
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
                    handleUtteranceFinished(utteranceId)
                }
            })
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
            _isSpeaking.value = false
            onSpeechDone()
        }
    }

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
        if (!enabled) {
            stop()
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
        if (!enabled || !isReady || clean.isEmpty()) return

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
        selectBestVoiceFor(targetLocale)
        tts?.setPitch(speechPitch)
        tts?.setSpeechRate(speechRate)

        if (!queueAdd) {
            pendingUtteranceIds.clear()
        }

        val utteranceId = UUID.randomUUID().toString()
        pendingUtteranceIds.add(utteranceId)

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, speechVolume)
        }
        val mode = if (queueAdd) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
        tts?.speak(clean, mode, params, utteranceId)
    }

    fun stop() {
        val wasSpeaking = _isSpeaking.value
        pendingUtteranceIds.clear()
        tts?.stop()
        _isSpeaking.value = false
        if (wasSpeaking) {
            onSpeechDone()
        }
    }

    fun shutdown() {
        pendingUtteranceIds.clear()
        tts?.stop()
        tts?.shutdown()
        tts = null
        isReady = false
        _isSpeaking.value = false
    }

    private fun selectBestVoiceFor(locale: Locale) {
        val engine = tts ?: return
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
                    return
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
            }

            val bestVoice = matching.maxByOrNull { voiceScore(it) }
            if (bestVoice != null) {
                engine.voice = bestVoice
                return
            }
        }

        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            val fallback = if (locale.language == "hi") Locale("en", "IN") else Locale.US
            val fbRes = engine.setLanguage(fallback)
            if (fbRes == TextToSpeech.LANG_MISSING_DATA || fbRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.US)
            }
        }
    }

    private fun voiceScore(voice: Voice): Int {
        var score = voice.quality
        if (voice.latency <= Voice.LATENCY_NORMAL) score += 50
        return score
    }
}
