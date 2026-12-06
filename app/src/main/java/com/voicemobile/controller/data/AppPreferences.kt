package com.voicemobile.controller.data

import android.content.Context
import android.content.SharedPreferences
import com.voicemobile.controller.domain.model.CommandAlias
import com.voicemobile.controller.domain.model.SafeAliasTarget
import com.voicemobile.controller.domain.parser.CommandAliasStore
import com.voicemobile.controller.voice.VoiceLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class PrivilegedBridgeMode {
    DISABLED,
    SHIZUKU_RISH,
    ROOT_SU
}

enum class AiProvider(val displayName: String, val defaultModel: String) {
    GEMINI("Google Gemini", "gemini-2.0-flash"),
    OPENAI_COMPATIBLE("OpenAI / Groq / Compatible", "gpt-4o-mini")
}

enum class AppThemeMode(val displayName: String) {
    DARK_SCI_FI("Dark Sci-Fi (JARVIS)"),
    LIGHT_HOLO("Light Holo"),
    SYSTEM("Follow System")
}

data class UserSettings(
    val language: VoiceLanguage = VoiceLanguage.AUTO_DETECT,
    val ttsEnabled: Boolean = true,
    val ttsSpeechRate: Float = 1.0f,
    val ttsVolume: Float = 1.0f,
    val ttsVoiceName: String? = null,
    val continuousListenEnabled: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val privacyMaskSensitiveNotifications: Boolean = true,
    val privilegedBridgeMode: PrivilegedBridgeMode = PrivilegedBridgeMode.DISABLED,
    val aiBrainEnabled: Boolean = false,
    val aiProvider: AiProvider = AiProvider.GEMINI,
    val aiApiKey: String = "",
    val aiModelName: String = "gemini-2.0-flash",
    val aiBaseUrl: String = "https://api.openai.com/v1/chat/completions",
    val themeMode: AppThemeMode = AppThemeMode.DARK_SCI_FI
)

class AppPreferences(context: Context) : CommandAliasStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    private val _aliases = MutableStateFlow(loadAliases())
    val aliasesFlow: StateFlow<List<CommandAlias>> = _aliases.asStateFlow()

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

    fun setTtsVoiceName(voiceName: String?) {
        val clean = voiceName?.trim()?.takeIf { it.isNotEmpty() }
        if (clean == null) {
            prefs.edit().remove(KEY_TTS_VOICE_NAME).apply()
        } else {
            prefs.edit().putString(KEY_TTS_VOICE_NAME, clean).apply()
        }
        _settings.value = _settings.value.copy(ttsVoiceName = clean)
    }

    fun setContinuousListenEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CONTINUOUS_LISTEN, enabled).apply()
        _settings.value = _settings.value.copy(continuousListenEnabled = enabled)
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WAKE_WORD_ENABLED, enabled).apply()
        _settings.value = _settings.value.copy(wakeWordEnabled = enabled)
    }

    fun setPrivacyMaskSensitiveNotifications(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PRIVACY_MASK_NOTIF, enabled).apply()
        _settings.value = _settings.value.copy(privacyMaskSensitiveNotifications = enabled)
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _settings.value = _settings.value.copy(themeMode = mode)
    }

    /**
     * Optional Root/Shizuku command bridge is strictly disabled by default and
     * only toggled when the user explicitly opts in via Settings.
     */
    fun setPrivilegedBridgeMode(mode: PrivilegedBridgeMode) {
        prefs.edit().putString(KEY_PRIVILEGED_MODE, mode.name).apply()
        _settings.value = _settings.value.copy(privilegedBridgeMode = mode)
    }

    fun setAiBrainConfig(
        enabled: Boolean,
        provider: AiProvider,
        apiKey: String,
        modelName: String,
        baseUrl: String
    ) {
        val cleanKey = apiKey.trim()
        val cleanModel = modelName.trim().ifEmpty { provider.defaultModel }
        val cleanUrl = baseUrl.trim().ifEmpty { "https://api.openai.com/v1/chat/completions" }
        prefs.edit()
            .putBoolean(KEY_AI_ENABLED, enabled)
            .putString(KEY_AI_PROVIDER, provider.name)
            .putString(KEY_AI_API_KEY, SecureKeyStore.encrypt(cleanKey))
            .putString(KEY_AI_MODEL, cleanModel)
            .putString(KEY_AI_BASE_URL, cleanUrl)
            .apply()
        _settings.value = _settings.value.copy(
            aiBrainEnabled = enabled,
            aiProvider = provider,
            aiApiKey = cleanKey,
            aiModelName = cleanModel,
            aiBaseUrl = cleanUrl
        )
    }

    override fun getAliases(): List<CommandAlias> = _aliases.value

    override fun addAlias(alias: CommandAlias) {
        val updated = _aliases.value
            .filterNot { it.phrase.equals(alias.phrase, ignoreCase = true) } + alias
        saveAliases(updated)
    }

    fun updateAlias(
        id: String,
        newPhrase: String,
        newTarget: SafeAliasTarget,
        newArgument: String?
    ) {
        val cleanPhrase = newPhrase.trim()
        if (cleanPhrase.isEmpty()) return
        val updated = _aliases.value.map { existing ->
            if (existing.id == id) {
                existing.copy(
                    phrase = cleanPhrase,
                    target = newTarget,
                    argument = newArgument?.trim()?.takeIf { it.isNotEmpty() }
                )
            } else {
                existing
            }
        }
        saveAliases(updated)
    }

    override fun removeAlias(id: String) {
        val updated = _aliases.value.filterNot { it.id == id }
        saveAliases(updated)
    }

    private fun saveAliases(list: List<CommandAlias>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("phrase", item.phrase)
                    put("target", item.target.name)
                    put("argument", item.argument ?: "")
                }
            )
        }
        prefs.edit().putString(KEY_ALIASES_JSON, arr.toString()).apply()
        _aliases.value = list
    }

    private fun loadAliases(): List<CommandAlias> {
        val raw = prefs.getString(KEY_ALIASES_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val target = SafeAliasTarget.entries.firstOrNull {
                        it.name == obj.optString("target")
                    } ?: continue
                    val phrase = obj.optString("phrase").trim()
                    if (phrase.isEmpty()) continue
                    add(
                        CommandAlias(
                            id = obj.optString("id", phrase),
                            phrase = phrase,
                            target = target,
                            argument = obj.optString("argument").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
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

        val providerName = prefs.getString(KEY_AI_PROVIDER, AiProvider.GEMINI.name)
        val aiProvider = AiProvider.entries.firstOrNull { it.name == providerName }
            ?: AiProvider.GEMINI

        val themeName = prefs.getString(KEY_THEME_MODE, AppThemeMode.DARK_SCI_FI.name)
        val themeMode = AppThemeMode.entries.firstOrNull { it.name == themeName }
            ?: AppThemeMode.DARK_SCI_FI

        val storedKey = prefs.getString(KEY_AI_API_KEY, "").orEmpty()
        val decryptedKey = SecureKeyStore.decrypt(storedKey)

        return UserSettings(
            language = language,
            ttsEnabled = prefs.getBoolean(KEY_TTS_ENABLED, true),
            ttsSpeechRate = prefs.getFloat(KEY_TTS_RATE, 1.0f).coerceIn(0.75f, 1.5f),
            ttsVolume = prefs.getFloat(KEY_TTS_VOLUME, 1.0f).coerceIn(0.2f, 1.0f),
            ttsVoiceName = prefs.getString(KEY_TTS_VOICE_NAME, null)?.takeIf { it.isNotBlank() },
            continuousListenEnabled = prefs.getBoolean(KEY_CONTINUOUS_LISTEN, false),
            wakeWordEnabled = prefs.getBoolean(KEY_WAKE_WORD_ENABLED, false),
            privacyMaskSensitiveNotifications = prefs.getBoolean(KEY_PRIVACY_MASK_NOTIF, true),
            privilegedBridgeMode = bridgeMode,
            aiBrainEnabled = prefs.getBoolean(KEY_AI_ENABLED, false),
            aiProvider = aiProvider,
            aiApiKey = decryptedKey,
            aiModelName = prefs.getString(KEY_AI_MODEL, aiProvider.defaultModel).orEmpty()
                .ifBlank { aiProvider.defaultModel },
            aiBaseUrl = prefs.getString(KEY_AI_BASE_URL, "https://api.openai.com/v1/chat/completions")
                .orEmpty().ifBlank { "https://api.openai.com/v1/chat/completions" },
            themeMode = themeMode
        )
    }

    companion object {
        private const val PREFS_NAME = "voice_controller_prefs"
        private const val KEY_LANGUAGE = "voice_language"
        private const val KEY_TTS_ENABLED = "tts_enabled"
        private const val KEY_TTS_RATE = "tts_speech_rate"
        private const val KEY_TTS_VOLUME = "tts_volume"
        private const val KEY_TTS_VOICE_NAME = "tts_voice_name"
        private const val KEY_CONTINUOUS_LISTEN = "continuous_listen"
        private const val KEY_WAKE_WORD_ENABLED = "wake_word_enabled"
        private const val KEY_PRIVACY_MASK_NOTIF = "privacy_mask_notifications"
        private const val KEY_PRIVILEGED_MODE = "privileged_bridge_mode"
        private const val KEY_AI_ENABLED = "ai_brain_enabled"
        private const val KEY_AI_PROVIDER = "ai_provider"
        private const val KEY_AI_API_KEY = "ai_api_key"
        private const val KEY_AI_MODEL = "ai_model_name"
        private const val KEY_AI_BASE_URL = "ai_base_url"
        private const val KEY_THEME_MODE = "app_theme_mode"
        private const val KEY_ALIASES_JSON = "custom_command_aliases_json"
    }
}
