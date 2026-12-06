package com.voicemobile.controller.executor

import com.voicemobile.controller.data.AiProvider
import com.voicemobile.controller.domain.model.BrightnessAction
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.ExtractedEntities
import com.voicemobile.controller.domain.model.MediaAction
import com.voicemobile.controller.domain.model.NavigationTarget
import com.voicemobile.controller.domain.model.ScrollDirection
import com.voicemobile.controller.domain.model.SettingsSection
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.model.VolumeAction
import com.voicemobile.controller.domain.parser.IntentLlmClient
import com.voicemobile.controller.domain.parser.SemanticParseResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Locale

data class AiDiagnostics(
    val totalRequests: Int = 0,
    val successfulRequests: Int = 0,
    val failedRequests: Int = 0,
    val rateLimitHits: Int = 0,
    val timeoutHits: Int = 0,
    val lastErrorMessage: String? = null,
    val lastLatencyMillis: Long = 0L
)

/**
 * Optional multi-provider LLM intent classifier + conversational AI brain
 * (Gemini or OpenAI-compatible) with usage/error/rate-limit monitoring and automatic
 * fallback to Local Semantic NLU when offline, unconfigured, or errored.
 */
class HttpLlmIntentClassifier(
    private val providerSelector: () -> AiProvider,
    private val apiKeyProvider: () -> String,
    private val modelProvider: () -> String,
    private val baseUrlProvider: () -> String,
    private val enabledProvider: () -> Boolean,
    private val networkChecker: () -> Boolean,
    private val httpTransport: ((endpoint: String, headers: Map<String, String>, body: String) -> Pair<Int, String>)? = null
) : IntentLlmClient {

    private val _diagnostics = MutableStateFlow(AiDiagnostics())
    val diagnostics: StateFlow<AiDiagnostics> = _diagnostics.asStateFlow()

    override fun isConfigured(): Boolean {
        return enabledProvider() && apiKeyProvider().trim().isNotEmpty()
    }

    suspend fun testConnection(): Pair<Boolean, String> {
        if (apiKeyProvider().trim().isEmpty()) {
            return false to "कृपया पहले API Key दर्ज करें (Enter an API key first)."
        }
        if (!networkChecker()) {
            recordFailure(lastError = "इंटरनेट उपलब्ध नहीं है (Offline)")
            return false to "इंटरनेट उपलब्ध नहीं है (No internet connection available)."
        }
        val started = System.currentTimeMillis()
        return withContext(Dispatchers.IO) {
            try {
                val provider = providerSelector()
                val apiKey = apiKeyProvider().trim()
                val model = modelProvider().trim().ifEmpty { provider.defaultModel }
                val baseUrl = baseUrlProvider().trim().ifEmpty { "https://api.openai.com/v1/chat/completions" }
                val prompt = buildPrompt("What is the battery percentage?", ConversationState.Idle, null)
                val raw = when (provider) {
                    AiProvider.GEMINI -> callGemini(apiKey, model, prompt)
                    AiProvider.OPENAI_COMPATIBLE -> callOpenAiCompatible(baseUrl, apiKey, model, prompt)
                }
                val parsed = raw?.let {
                    parseJsonCommand(it, ConversationState.Idle, "${provider.displayName} ($model)")
                }
                val latency = System.currentTimeMillis() - started
                if (parsed != null) {
                    recordSuccess(latency)
                    true to "कनेक्टेड (${latency}ms): ${parsed.entities.source} • Test intent: ${parsed.entities.intentName}"
                } else {
                    recordFailure(lastError = "अमान्य मॉडल प्रतिक्रिया (Invalid model JSON)")
                    false to "मॉडल से मान्य उत्तर नहीं मिला (Unexpected response format)."
                }
            } catch (_: SocketTimeoutException) {
                recordFailure(timeout = true, lastError = "API Timeout (समय समाप्त)")
                false to "समय समाप्त (API Timeout): मॉडल सर्वर से उत्तर समय पर नहीं मिला।"
            } catch (e: HttpStatusException) {
                val errMsg = mapHttpStatusError(e.code)
                recordFailure(rateLimited = e.code == 429, lastError = errMsg)
                false to errMsg
            } catch (e: Exception) {
                val errMsg = "कनेक्शन विफल: ${e.message ?: "अज्ञात त्रुटि"}"
                recordFailure(lastError = errMsg)
                false to errMsg
            }
        }
    }

    override suspend fun classify(
        transcript: String,
        conversationState: ConversationState,
        lastContactName: String?
    ): SemanticParseResult? {
        if (!isConfigured()) return null
        if (apiKeyProvider().trim().isEmpty() || !networkChecker()) return null

        val provider = providerSelector()
        val apiKey = apiKeyProvider().trim()
        val model = modelProvider().trim().ifEmpty { provider.defaultModel }
        val baseUrl = baseUrlProvider().trim().ifEmpty { "https://api.openai.com/v1/chat/completions" }
        val started = System.currentTimeMillis()

        return withContext(Dispatchers.IO) {
            try {
                val prompt = buildPrompt(transcript, conversationState, lastContactName)
                val rawJsonText = when (provider) {
                    AiProvider.GEMINI -> callGemini(apiKey, model, prompt)
                    AiProvider.OPENAI_COMPATIBLE -> callOpenAiCompatible(baseUrl, apiKey, model, prompt)
                }
                val latency = System.currentTimeMillis() - started
                val parsed = rawJsonText?.let {
                    parseJsonCommand(it, conversationState, "${provider.displayName} ($model)")
                }
                if (parsed != null) {
                    recordSuccess(latency)
                } else {
                    recordFailure(lastError = "Fallback to Offline NLU")
                }
                parsed
            } catch (_: SocketTimeoutException) {
                recordFailure(timeout = true, lastError = "API Timeout - Fallback to Offline NLU")
                null
            } catch (e: HttpStatusException) {
                recordFailure(rateLimited = e.code == 429, lastError = mapHttpStatusError(e.code))
                null
            } catch (e: Exception) {
                recordFailure(lastError = e.message ?: "LLM Request failed")
                null
            }
        }
    }

    private fun recordSuccess(latencyMs: Long) {
        val prev = _diagnostics.value
        _diagnostics.value = prev.copy(
            totalRequests = prev.totalRequests + 1,
            successfulRequests = prev.successfulRequests + 1,
            lastErrorMessage = null,
            lastLatencyMillis = latencyMs
        )
    }

    private fun recordFailure(
        rateLimited: Boolean = false,
        timeout: Boolean = false,
        lastError: String
    ) {
        val prev = _diagnostics.value
        _diagnostics.value = prev.copy(
            totalRequests = prev.totalRequests + 1,
            failedRequests = prev.failedRequests + 1,
            rateLimitHits = prev.rateLimitHits + if (rateLimited) 1 else 0,
            timeoutHits = prev.timeoutHits + if (timeout) 1 else 0,
            lastErrorMessage = lastError
        )
    }

    private fun mapHttpStatusError(code: Int): String = when (code) {
        401, 403 -> "अमान्य या अनधिकृत API Key (HTTP $code)"
        404 -> "चयनित मॉडल या Endpoint नहीं मिला (HTTP 404)"
        429 -> "Rate Limit पार हो गई (HTTP 429) — कृपया थोड़ी देर बाद प्रयास करें"
        in 500..599 -> "AI सर्वर अस्थायी रूप से व्यस्त है (HTTP $code)"
        else -> "API त्रुटि (HTTP $code)"
    }

    private class HttpStatusException(val code: Int) : IllegalStateException("HTTP $code")

    private suspend fun callGemini(apiKey: String, model: String, prompt: String): String? {
        val safeModel = UriSafe.encodeSegment(model)
        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/$safeModel:generateContent?key=$apiKey"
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
                    put("temperature", 0.15)
                    put("responseMimeType", "application/json")
                }
            )
        }.toString()

        val responseText = executePostWithRetry(
            endpoint = endpoint,
            headers = mapOf("Content-Type" to "application/json"),
            body = requestBody
        )
        val root = JSONObject(responseText)
        val candidates = root.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null
        return candidates.getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
    }

    private suspend fun callOpenAiCompatible(
        endpoint: String,
        apiKey: String,
        model: String,
        prompt: String
    ): String? {
        val cleanUrl = endpoint.trim()
        require(cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://localhost") || cleanUrl.startsWith("http://127.0.0.1")) {
            "Unsafe non-HTTPS AI endpoint rejected."
        }
        val requestBody = JSONObject().apply {
            put("model", model)
            put("temperature", 0.15)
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

        val responseText = executePostWithRetry(
            endpoint = cleanUrl,
            headers = mapOf(
                "Content-Type" to "application/json",
                "Authorization" to "Bearer $apiKey"
            ),
            body = requestBody
        )
        val root = JSONObject(responseText)
        val choices = root.optJSONArray("choices") ?: return null
        if (choices.length() == 0) return null
        return choices.getJSONObject(0)
            .getJSONObject("message")
            .getString("content")
    }

    /**
     * Performs at most 1 retry with brief backoff strictly on transient 5xx or socket timeouts,
     * never retrying authentication (401/403) or rate-limit (429) responses.
     */
    private suspend fun executePostWithRetry(
        endpoint: String,
        headers: Map<String, String>,
        body: String
    ): String {
        var lastException: Exception? = null
        for (attempt in 0..1) {
            try {
                val (code, responseText) = if (httpTransport != null) {
                    httpTransport.invoke(endpoint, headers, body)
                } else {
                    performHttpPost(endpoint, headers, body)
                }
                if (code in 200..299) {
                    return responseText
                }
                val httpEx = HttpStatusException(code)
                if (code in 500..599 && attempt == 0) {
                    lastException = httpEx
                    delay(350L)
                    continue
                }
                throw httpEx
            } catch (e: SocketTimeoutException) {
                lastException = e
                if (attempt == 0) {
                    delay(350L)
                    continue
                }
                throw e
            }
        }
        throw (lastException ?: IllegalStateException("AI request failed"))
    }

    private fun performHttpPost(
        endpoint: String,
        headers: Map<String, String>,
        body: String
    ): Pair<Int, String> {
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 4500
            readTimeout = 7000
            doOutput = true
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            conn.outputStream.bufferedWriter().use { it.write(body) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to text
        } finally {
            conn.disconnect()
        }
    }

    private object UriSafe {
        fun encodeSegment(raw: String): String =
            raw.trim().replace(Regex("""[^\w.-]"""), "")
    }

    private fun buildPrompt(
        transcript: String,
        state: ConversationState,
        lastContactName: String?
    ): String {
        return """
            You are JARVIS AI Voice Assistant for Android, fluent in Hindi, English, and Hinglish.
            Decide whether the user wants a mobile action OR a conversational answer.
            If a device action is ambiguous, do NOT guess unsafe actions — use UNKNOWN or ask via CHAT.
            Return ONLY valid JSON:
            {"intent": "...", "app": null, "contact": null, "message": null, "query": null, "direction": null, "section": null, "city": null, "hour24": null, "minute": null, "seconds": null, "percent": null, "reply": null}
            Allowed intents:
            OPEN_APP, CLOSE_APP, SEARCH_IN_APP, SEND_WHATSAPP, OPEN_WHATSAPP_CHAT, COMPOSE_SMS, COMPOSE_EMAIL,
            CALL_CONTACT, OPEN_CONTACTS, GET_BATTERY, GET_DEVICE_INFO, GET_WEATHER, GET_TIME, GET_DATE,
            SET_ALARM, SET_TIMER, SET_REMINDER, BRIGHTNESS_UP, BRIGHTNESS_DOWN, BRIGHTNESS_SET,
            MEDIA_PLAY, MEDIA_PAUSE, MEDIA_NEXT, MEDIA_PREVIOUS, NAVIGATE_MAPS, READ_NOTIFICATIONS,
            READ_SCREEN, NAVIGATE_BACK, NAVIGATE_HOME, NAVIGATE_RECENTS, NAVIGATE_NOTIFICATIONS,
            NAVIGATE_QUICK_SETTINGS, LOCK_SCREEN, SCREENSHOT, SCROLL, TAP, TYPE_TEXT,
            VOLUME_UP, VOLUME_DOWN, VOLUME_MUTE, VOLUME_UNMUTE, VOLUME_SET,
            TORCH_ON, TORCH_OFF, OPEN_SETTINGS, CONFIRM, CANCEL, REPEAT_LAST, STOP_SPEAKING, HELP, CHAT, UNKNOWN.
            For general Q&A / conversation, set intent="CHAT" and provide a concise natural answer in the user's language in "reply".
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

        val obj = try {
            JSONObject(cleaned)
        } catch (_: Exception) {
            return null
        }
        val intent = obj.optString("intent", "UNKNOWN").uppercase(Locale.ROOT)
        fun safeField(key: String): String? = obj.optString(key)
            .takeIf { it.isNotBlank() && it != "null" }
            ?.takeUnless { v ->
                val lower = v.lowercase(Locale.ROOT)
                lower.contains("rm -rf") || lower.startsWith("su -c") || lower.startsWith("sh -c")
            }
        val app = safeField("app")
        val contact = safeField("contact")
        val message = safeField("message")
        val query = safeField("query")
        val direction = safeField("direction")
        val section = safeField("section")
        val city = safeField("city")
        val reply = safeField("reply")

        val command: VoiceCommand = when (intent) {
            "OPEN_APP" -> app?.let { VoiceCommand.OpenApp(it) } ?: VoiceCommand.Unknown(cleaned)
            "CLOSE_APP" -> VoiceCommand.CloseApp(app)
            "SEARCH_IN_APP" -> VoiceCommand.SearchInApp(app, query.orEmpty())
            "SEND_WHATSAPP" -> VoiceCommand.SendWhatsAppMessage(contact.orEmpty(), message)
            "OPEN_WHATSAPP_CHAT" -> contact?.let { VoiceCommand.OpenWhatsAppChat(it) } ?: VoiceCommand.Unknown(cleaned)
            "COMPOSE_SMS" -> VoiceCommand.ComposeSms(contact.orEmpty(), message)
            "COMPOSE_EMAIL" -> VoiceCommand.ComposeEmail(contact.orEmpty(), query, message)
            "CALL_CONTACT" -> VoiceCommand.CallContact(contact.orEmpty())
            "OPEN_CONTACTS" -> VoiceCommand.OpenContacts
            "GET_BATTERY" -> VoiceCommand.GetBatteryStatus
            "GET_DEVICE_INFO" -> VoiceCommand.GetDeviceInfo
            "GET_WEATHER" -> VoiceCommand.GetWeather(city)
            "GET_TIME" -> VoiceCommand.GetTime
            "GET_DATE" -> VoiceCommand.GetDate
            "SET_ALARM" -> {
                val h = obj.optInt("hour24", -1)
                val m = obj.optInt("minute", 0).coerceIn(0, 59)
                if (h in 0..23) VoiceCommand.SetAlarm(h, m, message) else VoiceCommand.Unknown(cleaned)
            }
            "SET_TIMER" -> {
                val sec = obj.optInt("seconds", -1)
                if (sec > 0) VoiceCommand.SetTimer(sec, message) else VoiceCommand.Unknown(cleaned)
            }
            "SET_REMINDER" -> VoiceCommand.SetReminder(message ?: query ?: "Reminder", null)
            "BRIGHTNESS_UP" -> VoiceCommand.Brightness(BrightnessAction.UP)
            "BRIGHTNESS_DOWN" -> VoiceCommand.Brightness(BrightnessAction.DOWN)
            "BRIGHTNESS_SET" -> {
                val pct = obj.optInt("percent", -1)
                if (pct in 0..100) VoiceCommand.Brightness(BrightnessAction.SET, pct) else VoiceCommand.Unknown(cleaned)
            }
            "MEDIA_PLAY" -> VoiceCommand.MediaControl(MediaAction.PLAY)
            "MEDIA_PAUSE" -> VoiceCommand.MediaControl(MediaAction.PAUSE)
            "MEDIA_NEXT" -> VoiceCommand.MediaControl(MediaAction.NEXT)
            "MEDIA_PREVIOUS" -> VoiceCommand.MediaControl(MediaAction.PREVIOUS)
            "NAVIGATE_MAPS" -> (query ?: city)?.let { VoiceCommand.NavigateMaps(it) } ?: VoiceCommand.Unknown(cleaned)
            "READ_NOTIFICATIONS" -> VoiceCommand.ReadNotifications(app)
            "READ_SCREEN" -> VoiceCommand.ReadScreen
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
            "VOLUME_SET" -> {
                val pct = obj.optInt("percent", -1)
                if (pct in 0..100) VoiceCommand.Volume(VolumeAction.SET, pct) else VoiceCommand.Unknown(cleaned)
            }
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
            "REPEAT_LAST" -> VoiceCommand.RepeatLastResponse
            "STOP_SPEAKING" -> VoiceCommand.StopSpeaking
            "HELP" -> VoiceCommand.Help
            "CHAT" -> reply?.let { VoiceCommand.ChatReply(it) } ?: VoiceCommand.Unknown(cleaned)
            else -> return null
        }

        if (command is VoiceCommand.Unknown) return null

        val entities = ExtractedEntities(
            intentName = command::class.simpleName ?: intent,
            action = intent.lowercase(Locale.ROOT),
            application = app,
            contactName = contact,
            messageContent = message ?: reply,
            searchQuery = query,
            previousContext = state::class.simpleName ?: "Idle",
            source = sourceLabel
        )
        return SemanticParseResult(command, entities)
    }
}
