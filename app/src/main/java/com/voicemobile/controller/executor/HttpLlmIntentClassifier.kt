package com.voicemobile.controller.executor

import com.voicemobile.controller.data.AiProvider
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.ExtractedEntities
import com.voicemobile.controller.domain.model.NavigationTarget
import com.voicemobile.controller.domain.model.ScrollDirection
import com.voicemobile.controller.domain.model.SettingsSection
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.model.VolumeAction
import com.voicemobile.controller.domain.parser.IntentLlmClient
import com.voicemobile.controller.domain.parser.SemanticParseResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Optional multi-provider LLM intent classifier (Gemini or OpenAI-compatible)
 * used when enabled by the user. Gracefully returns null on offline/errors so
 * Local Semantic NLU handles execution reliably.
 */
class HttpLlmIntentClassifier(
    private val providerSelector: () -> AiProvider,
    private val apiKeyProvider: () -> String,
    private val modelProvider: () -> String,
    private val baseUrlProvider: () -> String,
    private val enabledProvider: () -> Boolean,
    private val networkChecker: () -> Boolean
) : IntentLlmClient {

    override fun isConfigured(): Boolean {
        return enabledProvider() && apiKeyProvider().trim().isNotEmpty()
    }

    suspend fun testConnection(): Pair<Boolean, String> {
        if (apiKeyProvider().trim().isEmpty()) {
            return false to "Enter an API key first."
        }
        if (!networkChecker()) {
            return false to "No internet connection available."
        }
        val res = classifyInternal(
            transcript = "What is the battery percentage?",
            conversationState = ConversationState.Idle,
            lastContactName = null,
            bypassEnabledFlag = true
        )
        return if (res != null) {
            true to "Connected: ${res.entities.source} classified test query as ${res.entities.intentName}."
        } else {
            false to "Connection failed or invalid API key/model/endpoint."
        }
    }

    override suspend fun classify(
        transcript: String,
        conversationState: ConversationState,
        lastContactName: String?
    ): SemanticParseResult? {
        return classifyInternal(transcript, conversationState, lastContactName, bypassEnabledFlag = false)
    }

    private suspend fun classifyInternal(
        transcript: String,
        conversationState: ConversationState,
        lastContactName: String?,
        bypassEnabledFlag: Boolean
    ): SemanticParseResult? {
        if (!bypassEnabledFlag && !isConfigured()) return null
        if (apiKeyProvider().trim().isEmpty() || !networkChecker()) return null

        val provider = providerSelector()
        val apiKey = apiKeyProvider().trim()
        val model = modelProvider().trim().ifEmpty { provider.defaultModel }
        val baseUrl = baseUrlProvider().trim().ifEmpty { "https://api.openai.com/v1/chat/completions" }

        return withContext(Dispatchers.IO) {
            try {
                val prompt = buildPrompt(transcript, conversationState, lastContactName)
                val rawJsonText = when (provider) {
                    AiProvider.GEMINI -> callGemini(apiKey, model, prompt)
                    AiProvider.OPENAI_COMPATIBLE -> callOpenAiCompatible(baseUrl, apiKey, model, prompt)
                } ?: return@withContext null

                parseJsonCommand(rawJsonText, conversationState, "${provider.displayName} ($model)")
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun callGemini(apiKey: String, model: String, prompt: String): String? {
        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val requestBody = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", prompt))
                    )
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.1)
                    put("responseMimeType", "application/json")
                }
            )
        }.toString()

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 3500
            readTimeout = 4500
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }

        try {
            conn.outputStream.bufferedWriter().use { it.write(requestBody) }
            if (conn.responseCode !in 200..299) return null
            val responseText = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(responseText)
            val candidates = root.optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null
            return candidates.getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
        } finally {
            conn.disconnect()
        }
    }

    private fun callOpenAiCompatible(
        endpoint: String,
        apiKey: String,
        model: String,
        prompt: String
    ): String? {
        val requestBody = JSONObject().apply {
            put("model", model)
            put("temperature", 0.1)
            put(
                "messages",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", prompt)
                    }
                )
            )
        }.toString()

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 3500
            readTimeout = 4500
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $apiKey")
        }

        try {
            conn.outputStream.bufferedWriter().use { it.write(requestBody) }
            if (conn.responseCode !in 200..299) return null
            val responseText = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(responseText)
            val choices = root.optJSONArray("choices") ?: return null
            if (choices.length() == 0) return null
            return choices.getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
        } finally {
            conn.disconnect()
        }
    }

    private fun buildPrompt(
        transcript: String,
        state: ConversationState,
        lastContactName: String?
    ): String {
        return """
            You are the intent parser for JARVIS Android Voice Assistant supporting Hindi, English, and Hinglish.
            Return ONLY valid JSON with fields:
            {"intent": "...", "app": null, "contact": null, "message": null, "query": null, "direction": null, "section": null, "city": null}
            Allowed intents:
            OPEN_APP, CLOSE_APP, SEARCH_IN_APP, SEND_WHATSAPP, CALL_CONTACT, OPEN_CONTACTS,
            GET_BATTERY, GET_WEATHER, GET_TIME, NAVIGATE_BACK, NAVIGATE_HOME, NAVIGATE_RECENTS,
            NAVIGATE_NOTIFICATIONS, NAVIGATE_QUICK_SETTINGS, LOCK_SCREEN, SCREENSHOT,
            SCROLL, TAP, TYPE_TEXT, VOLUME_UP, VOLUME_DOWN, VOLUME_MUTE, VOLUME_UNMUTE,
            TORCH_ON, TORCH_OFF, OPEN_SETTINGS, CONFIRM, CANCEL, HELP, UNKNOWN.
            Current context: ${state::class.simpleName}, lastContact=$lastContactName.
            User utterance: "$transcript"
        """.trimIndent()
    }

    private fun parseJsonCommand(
        rawContent: String,
        state: ConversationState,
        sourceLabel: String
    ): SemanticParseResult? {
        val cleaned = rawContent
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val obj = JSONObject(cleaned)
        val intent = obj.optString("intent", "UNKNOWN").uppercase(Locale.ROOT)
        val app = obj.optString("app").takeIf { it.isNotBlank() && it != "null" }
        val contact = obj.optString("contact").takeIf { it.isNotBlank() && it != "null" }
        val message = obj.optString("message").takeIf { it.isNotBlank() && it != "null" }
        val query = obj.optString("query").takeIf { it.isNotBlank() && it != "null" }
        val direction = obj.optString("direction").takeIf { it.isNotBlank() && it != "null" }
        val section = obj.optString("section").takeIf { it.isNotBlank() && it != "null" }
        val city = obj.optString("city").takeIf { it.isNotBlank() && it != "null" }

        val command: VoiceCommand = when (intent) {
            "OPEN_APP" -> app?.let { VoiceCommand.OpenApp(it) } ?: VoiceCommand.Unknown(cleaned)
            "CLOSE_APP" -> VoiceCommand.CloseApp(app)
            "SEARCH_IN_APP" -> VoiceCommand.SearchInApp(app, query.orEmpty())
            "SEND_WHATSAPP" -> VoiceCommand.SendWhatsAppMessage(contact.orEmpty(), message)
            "CALL_CONTACT" -> VoiceCommand.CallContact(contact.orEmpty())
            "OPEN_CONTACTS" -> VoiceCommand.OpenContacts
            "GET_BATTERY" -> VoiceCommand.GetBatteryStatus
            "GET_WEATHER" -> VoiceCommand.GetWeather(city)
            "GET_TIME" -> VoiceCommand.GetTime
            "NAVIGATE_BACK" -> VoiceCommand.Navigate(NavigationTarget.BACK)
            "NAVIGATE_HOME" -> VoiceCommand.Navigate(NavigationTarget.HOME)
            "NAVIGATE_RECENTS" -> VoiceCommand.Navigate(NavigationTarget.RECENTS)
            "NAVIGATE_NOTIFICATIONS" -> VoiceCommand.Navigate(NavigationTarget.NOTIFICATIONS)
            "NAVIGATE_QUICK_SETTINGS" -> VoiceCommand.Navigate(NavigationTarget.QUICK_SETTINGS)
            "LOCK_SCREEN" -> VoiceCommand.Navigate(NavigationTarget.LOCK_SCREEN)
            "SCREENSHOT" -> VoiceCommand.Navigate(NavigationTarget.SCREENSHOT)
            "SCROLL" -> {
                val dir = when (direction?.uppercase(Locale.ROOT)) {
                    "UP" -> ScrollDirection.UP
                    "LEFT" -> ScrollDirection.LEFT
                    "RIGHT" -> ScrollDirection.RIGHT
                    else -> ScrollDirection.DOWN
                }
                VoiceCommand.Scroll(dir)
            }
            "TAP" -> query?.let { VoiceCommand.TapTarget(it) } ?: VoiceCommand.Unknown(cleaned)
            "TYPE_TEXT" -> message?.let { VoiceCommand.TypeText(it) } ?: VoiceCommand.Unknown(cleaned)
            "VOLUME_UP" -> VoiceCommand.Volume(VolumeAction.UP)
            "VOLUME_DOWN" -> VoiceCommand.Volume(VolumeAction.DOWN)
            "VOLUME_MUTE" -> VoiceCommand.Volume(VolumeAction.MUTE)
            "VOLUME_UNMUTE" -> VoiceCommand.Volume(VolumeAction.UNMUTE)
            "TORCH_ON" -> VoiceCommand.Torch(true)
            "TORCH_OFF" -> VoiceCommand.Torch(false)
            "OPEN_SETTINGS" -> {
                val sec = SettingsSection.entries.firstOrNull {
                    it.name.equals(section, ignoreCase = true)
                } ?: SettingsSection.GENERAL
                VoiceCommand.OpenSettings(sec)
            }
            "CONFIRM" -> VoiceCommand.ConfirmAction
            "CANCEL" -> VoiceCommand.CancelAction
            "HELP" -> VoiceCommand.Help
            else -> return null
        }

        if (command is VoiceCommand.Unknown) return null

        val entities = ExtractedEntities(
            intentName = command::class.simpleName ?: intent,
            action = intent.lowercase(Locale.ROOT),
            application = app,
            contactName = contact,
            messageContent = message,
            searchQuery = query,
            previousContext = state::class.simpleName ?: "Idle",
            source = sourceLabel
        )
        return SemanticParseResult(command, entities)
    }
}
