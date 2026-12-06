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

/**
 * Natural multilingual Text-to-Speech manager that selects high-quality voices
 * per [LanguageStyle], supports adjustable speed/volume, tracks queued utterances
 * so the microphone resumes only after ALL queued announcements finish, and prevents
 * consecutive duplicate speech.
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
    private var speechVolume = 1.0f
    private var defaultEnglishLocale: Locale = Locale("en", "IN")

    private var lastSpokenText: String? = null
    private var lastSpokenAtMillis: Long = 0L
    private val pendingUtteranceIds: MutableSet<String> =
        Collections.synchronizedSet(mutableSetOf())

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isReady = true
            tts?.setPitch(1.0f)
            tts?.setSpeechRate(speechRate)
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

    fun setSpeechVolume(volume: Float) {
        speechVolume = volume.coerceIn(0.2f, 1.0f)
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
        if (!queueAdd && clean == lastSpokenText && (now - lastSpokenAtMillis) < 2500L) {
            return
        }
        lastSpokenText = clean
        lastSpokenAtMillis = now

        val targetLocale = when (languageStyle) {
            LanguageStyle.HINDI, LanguageStyle.HINGLISH -> Locale("hi", "IN")
            LanguageStyle.ENGLISH -> defaultEnglishLocale
        }
        selectBestVoiceFor(targetLocale)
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
        pendingUtteranceIds.clear()
        tts?.stop()
        _isSpeaking.value = false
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
