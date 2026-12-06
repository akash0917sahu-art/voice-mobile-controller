package com.voicemobile.controller.data

import android.content.Context
import android.content.SharedPreferences
import com.voicemobile.controller.domain.model.CommandAlias
import com.voicemobile.controller.domain.model.CommandLogEntry
import com.voicemobile.controller.domain.model.SafeAliasTarget
import com.voicemobile.controller.domain.model.TaskRepeatRule
import com.voicemobile.controller.domain.parser.CommandAliasStore
import com.voicemobile.controller.domain.parser.JarvisTask
import com.voicemobile.controller.domain.parser.TaskMemoryStore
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
    val ttsPitch: Float = 1.0f,
    val ttsVolume: Float = 1.0f,
    val ttsVoiceName: String? = null,
    val continuousListenEnabled: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val privacyMaskSensitiveNotifications: Boolean = true,
    val saveHistoryEnabled: Boolean = false,
    val userName: String = "Sir",
    val defaultCity: String = "",
    val privilegedBridgeMode: PrivilegedBridgeMode = PrivilegedBridgeMode.DISABLED,
    val aiBrainEnabled: Boolean = false,
    val aiProvider: AiProvider = AiProvider.GEMINI,
    val aiApiKey: String = "",
    val aiModelName: String = "gemini-2.0-flash",
    val aiBaseUrl: String = "https://api.openai.com/v1/chat/completions",
    val themeMode: AppThemeMode = AppThemeMode.DARK_SCI_FI
)

class AppPreferences(context: Context) : CommandAliasStore, TaskMemoryStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    private val _aliases = MutableStateFlow(loadAliases())
    val aliasesFlow: StateFlow<List<CommandAlias>> = _aliases.asStateFlow()

    private val _tasks = MutableStateFlow(loadTasks())
    val tasksFlow: StateFlow<List<JarvisTask>> = _tasks.asStateFlow()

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

    fun setTtsPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.75f, 1.35f)
        prefs.edit().putFloat(KEY_TTS_PITCH, clamped).apply()
        _settings.value = _settings.value.copy(ttsPitch = clamped)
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

    fun setSaveHistoryEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SAVE_HISTORY, enabled).apply()
        _settings.value = _settings.value.copy(saveHistoryEnabled = enabled)
        if (!enabled) {
            prefs.edit().remove(KEY_HISTORY_JSON).apply()
        }
    }

    fun setPersonalProfile(userName: String, defaultCity: String) {
        val cleanName = userName.trim().ifEmpty { "Sir" }
        val cleanCity = defaultCity.trim()
        prefs.edit()
            .putString(KEY_USER_NAME, cleanName)
            .putString(KEY_DEFAULT_CITY, cleanCity)
            .apply()
        _settings.value = _settings.value.copy(
            userName = cleanName,
            defaultCity = cleanCity
        )
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _settings.value = _settings.value.copy(themeMode = mode)
    }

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

    // Command Aliases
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
        saveAliases(_aliases.value.filterNot { it.id == id })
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

    // Persistent Tasks & Repeating Reminders (non-sensitive only)
    override fun getTasks(): List<JarvisTask> = _tasks.value

    override fun addTask(task: JarvisTask) {
        if (containsSensitiveSecret(task.title)) return
        val updated = listOf(task) + _tasks.value.filterNot {
            it.title.equals(task.title, ignoreCase = true)
        }
        saveTasks(updated.take(40))
    }

    override fun toggleTaskCompleted(id: String) {
        saveTasks(_tasks.value.map { if (it.id == id) it.copy(completed = !it.completed) else it })
    }

    override fun updateTask(id: String, title: String, dueNote: String, repeatRule: TaskRepeatRule) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty() || containsSensitiveSecret(cleanTitle)) return
        saveTasks(
            _tasks.value.map {
                if (it.id == id) {
                    it.copy(title = cleanTitle, dueNote = dueNote.trim(), repeatRule = repeatRule)
                } else {
                    it
                }
            }
        )
    }

    override fun removeTask(id: String) {
        saveTasks(_tasks.value.filterNot { it.id == id })
    }

    override fun clearTasks() {
        saveTasks(emptyList())
    }

    private fun saveTasks(list: List<JarvisTask>) {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("dueNote", t.dueNote)
                    put("repeatRule", t.repeatRule.name)
                    put("completed", t.completed)
                    put("createdAtMillis", t.createdAtMillis)
                }
            )
        }
        prefs.edit().putString(KEY_TASKS_JSON, arr.toString()).apply()
        _tasks.value = list
    }

    private fun loadTasks(): List<JarvisTask> {
        val raw = prefs.getString(KEY_TASKS_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val title = obj.optString("title").trim()
                    if (title.isEmpty()) continue
                    val repeat = TaskRepeatRule.entries.firstOrNull {
                        it.name == obj.optString("repeatRule")
                    } ?: TaskRepeatRule.NONE
                    add(
                        JarvisTask(
                            id = obj.optString("id", title),
                            title = title,
                            dueNote = obj.optString("dueNote", ""),
                            repeatRule = repeat,
                            completed = obj.optBoolean("completed", false),
                            createdAtMillis = obj.optLong("createdAtMillis", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // Privacy-controlled Command History persistence (never stores passwords/OTPs/tokens)
    fun saveHistoryIfAllowed(entries: List<CommandLogEntry>) {
        if (!_settings.value.saveHistoryEnabled) {
            prefs.edit().remove(KEY_HISTORY_JSON).apply()
            return
        }
        val arr = JSONArray()
        entries
            .filterNot { containsSensitiveSecret(it.rawTranscript) || containsSensitiveSecret(it.resultMessage) }
            .take(50)
            .forEach { e ->
                arr.put(
                    JSONObject().apply {
                        put("id", e.id)
                        put("timestampMillis", e.timestampMillis)
                        put("rawTranscript", e.rawTranscript)
                        put("parsedSummary", e.parsedSummary)
                        put("success", e.success)
                        put("resultMessage", e.resultMessage)
                        put("verified", e.verified)
                    }
                )
            }
        prefs.edit().putString(KEY_HISTORY_JSON, arr.toString()).apply()
    }

    fun loadHistoryIfAllowed(): List<CommandLogEntry> {
        if (!_settings.value.saveHistoryEnabled) return emptyList()
        val raw = prefs.getString(KEY_HISTORY_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        CommandLogEntry(
                            id = obj.optLong("id", i + 1L),
                            timestampMillis = obj.optLong("timestampMillis", 0L),
                            rawTranscript = obj.optString("rawTranscript", ""),
                            parsedSummary = obj.optString("parsedSummary", ""),
                            success = obj.optBoolean("success", true),
                            resultMessage = obj.optString("resultMessage", ""),
                            verified = obj.optBoolean("verified", true)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun clearSavedHistory() {
        prefs.edit().remove(KEY_HISTORY_JSON).apply()
    }

    /**
     * Exports non-sensitive memory (preferences without API keys, custom shortcuts,
     * tasks, and safe history) for user backup. Never includes API keys or OTPs.
     */
    fun exportSafeMemoryJson(logs: List<CommandLogEntry>): String {
        val current = _settings.value
        val root = JSONObject()
        root.put(
            "preferences",
            JSONObject().apply {
                put("userName", current.userName)
                put("defaultCity", current.defaultCity)
                put("language", current.language.name)
                put("ttsPitch", current.ttsPitch)
                put("ttsSpeechRate", current.ttsSpeechRate)
                put("wakeWordEnabled", current.wakeWordEnabled)
                put("themeMode", current.themeMode.name)
            }
        )
        root.put(
            "customAliases",
            JSONArray().apply {
                _aliases.value.forEach { a ->
                    put(
                        JSONObject().apply {
                            put("phrase", a.phrase)
                            put("target", a.target.name)
                            put("argument", a.argument ?: "")
                        }
                    )
                }
            }
        )
        root.put(
            "tasks",
            JSONArray().apply {
                _tasks.value.forEach { t ->
                    put(
                        JSONObject().apply {
                            put("title", t.title)
                            put("dueNote", t.dueNote)
                            put("repeatRule", t.repeatRule.name)
                            put("completed", t.completed)
                        }
                    )
                }
            }
        )
        root.put(
            "safeHistoryCount",
            logs.count { !containsSensitiveSecret(it.rawTranscript) }
        )
        return root.toString(2)
    }

    private fun containsSensitiveSecret(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("password") ||
            lower.contains("passcode") ||
            lower.contains("otp") ||
            lower.contains("cvv") ||
            lower.contains("api key") ||
            lower.contains("token") ||
            lower.contains("पासवर्ड") ||
            lower.contains("ओटीपी")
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
            ttsPitch = prefs.getFloat(KEY_TTS_PITCH, 1.0f).coerceIn(0.75f, 1.35f),
            ttsVolume = prefs.getFloat(KEY_TTS_VOLUME, 1.0f).coerceIn(0.2f, 1.0f),
            ttsVoiceName = prefs.getString(KEY_TTS_VOICE_NAME, null)?.takeIf { it.isNotBlank() },
            continuousListenEnabled = prefs.getBoolean(KEY_CONTINUOUS_LISTEN, false),
            wakeWordEnabled = prefs.getBoolean(KEY_WAKE_WORD_ENABLED, false),
            privacyMaskSensitiveNotifications = prefs.getBoolean(KEY_PRIVACY_MASK_NOTIF, true),
            saveHistoryEnabled = prefs.getBoolean(KEY_SAVE_HISTORY, false),
            userName = prefs.getString(KEY_USER_NAME, "Sir").orEmpty().ifBlank { "Sir" },
            defaultCity = prefs.getString(KEY_DEFAULT_CITY, "").orEmpty(),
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
        private const val KEY_TTS_PITCH = "tts_pitch"
        private const val KEY_TTS_VOLUME = "tts_volume"
        private const val KEY_TTS_VOICE_NAME = "tts_voice_name"
        private const val KEY_CONTINUOUS_LISTEN = "continuous_listen"
        private const val KEY_WAKE_WORD_ENABLED = "wake_word_enabled"
        private const val KEY_PRIVACY_MASK_NOTIF = "privacy_mask_notifications"
        private const val KEY_SAVE_HISTORY = "save_history_enabled"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_DEFAULT_CITY = "default_city"
        private const val KEY_PRIVILEGED_MODE = "privileged_bridge_mode"
        private const val KEY_AI_ENABLED = "ai_brain_enabled"
        private const val KEY_AI_PROVIDER = "ai_provider"
        private const val KEY_AI_API_KEY = "ai_api_key"
        private const val KEY_AI_MODEL = "ai_model_name"
        private const val KEY_AI_BASE_URL = "ai_base_url"
        private const val KEY_THEME_MODE = "app_theme_mode"
        private const val KEY_ALIASES_JSON = "custom_command_aliases_json"
        private const val KEY_TASKS_JSON = "saved_tasks_json"
        private const val KEY_HISTORY_JSON = "saved_history_json"
    }
}
