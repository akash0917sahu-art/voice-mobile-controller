package com.voicemobile.controller.data

import android.content.Context
import android.content.SharedPreferences
import com.voicemobile.controller.voice.VoiceLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PrivilegedBridgeMode {
    DISABLED,
    SHIZUKU_RISH,
    ROOT_SU
}

data class UserSettings(
    val language: VoiceLanguage = VoiceLanguage.AUTO_DETECT,
    val ttsEnabled: Boolean = true,
    val ttsSpeechRate: Float = 1.0f,
    val ttsVolume: Float = 1.0f,
    val continuousListenEnabled: Boolean = false,
    val privilegedBridgeMode: PrivilegedBridgeMode = PrivilegedBridgeMode.DISABLED
)

class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    fun setLanguage(language: VoiceLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.name).apply()
        _settings.value = _settings.value.copy(language = language)
    }

    fun setTtsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TTS_ENABLED, enabled).apply()
        _settings.value = _settings.value.copy(ttsEnabled = enabled)
    }

    fun setTtsSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.75f, 1.5f)
        prefs.edit().putFloat(KEY_TTS_RATE, clamped).apply()
        _settings.value = _settings.value.copy(ttsSpeechRate = clamped)
    }

    fun setTtsVolume(volume: Float) {
        val clamped = volume.coerceIn(0.2f, 1.0f)
        prefs.edit().putFloat(KEY_TTS_VOLUME, clamped).apply()
        _settings.value = _settings.value.copy(ttsVolume = clamped)
    }

    fun setContinuousListenEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CONTINUOUS_LISTEN, enabled).apply()
        _settings.value = _settings.value.copy(continuousListenEnabled = enabled)
    }

    /**
     * Optional Root/Shizuku command bridge is strictly disabled by default and
     * only toggled when the user explicitly opts in via Settings.
     */
    fun setPrivilegedBridgeMode(mode: PrivilegedBridgeMode) {
        prefs.edit().putString(KEY_PRIVILEGED_MODE, mode.name).apply()
        _settings.value = _settings.value.copy(privilegedBridgeMode = mode)
    }

    private fun loadSettings(): UserSettings {
        val langName = prefs.getString(KEY_LANGUAGE, VoiceLanguage.AUTO_DETECT.name)
        val language = when (langName) {
            "HINGLISH_AUTO" -> VoiceLanguage.AUTO_DETECT
            else -> VoiceLanguage.entries.firstOrNull { it.name == langName }
                ?: VoiceLanguage.AUTO_DETECT
        }

        val modeName = prefs.getString(KEY_PRIVILEGED_MODE, PrivilegedBridgeMode.DISABLED.name)
        val bridgeMode = PrivilegedBridgeMode.entries.firstOrNull { it.name == modeName }
            ?: PrivilegedBridgeMode.DISABLED

        return UserSettings(
            language = language,
            ttsEnabled = prefs.getBoolean(KEY_TTS_ENABLED, true),
            ttsSpeechRate = prefs.getFloat(KEY_TTS_RATE, 1.0f).coerceIn(0.75f, 1.5f),
            ttsVolume = prefs.getFloat(KEY_TTS_VOLUME, 1.0f).coerceIn(0.2f, 1.0f),
            continuousListenEnabled = prefs.getBoolean(KEY_CONTINUOUS_LISTEN, false),
            privilegedBridgeMode = bridgeMode
        )
    }

    companion object {
        private const val PREFS_NAME = "voice_controller_prefs"
        private const val KEY_LANGUAGE = "voice_language"
        private const val KEY_TTS_ENABLED = "tts_enabled"
        private const val KEY_TTS_RATE = "tts_speech_rate"
        private const val KEY_TTS_VOLUME = "tts_volume"
        private const val KEY_CONTINUOUS_LISTEN = "continuous_listen"
        private const val KEY_PRIVILEGED_MODE = "privileged_bridge_mode"
    }
}
