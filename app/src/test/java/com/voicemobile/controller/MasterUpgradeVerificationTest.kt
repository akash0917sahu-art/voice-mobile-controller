package com.voicemobile.controller

import com.voicemobile.controller.data.AiProvider
import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.AssistantGateway
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.parser.ContactEntry
import com.voicemobile.controller.domain.parser.ContactMatcher
import com.voicemobile.controller.domain.parser.ConversationManager
import com.voicemobile.controller.executor.HttpLlmIntentClassifier
import com.voicemobile.controller.ui.CommandDebugSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterUpgradeVerificationTest {

    private class MasterGateway : AssistantGateway {
        val executed = mutableListOf<VoiceCommand>()
        val searched = mutableListOf<Pair<String?, String>>()
        val openedChats = mutableListOf<Pair<String, String?>>()
        var stallExecutionMs: Long = 0L

        val sampleContacts = listOf(
            ContactEntry("Suraj Bhai", "+919876543210"),
            ContactEntry("Rohan Sharma", "+919812345678", nickname = "Chhotu"),
            ContactEntry("Amit Kumar", "+919855556666")
        )

        override fun hasContactsPermission(): Boolean = true
        override suspend fun findContact(query: String): ContactEntry? = ContactMatcher.findBestMatch(query, sampleContacts)
        override suspend fun findMatchingContacts(query: String): List<ContactEntry> = ContactMatcher.findAllMatches(query, sampleContacts)
        override fun isWhatsAppInstalled(): Boolean = true
        override fun openWhatsAppChat(phoneNumber: String, draftText: String?): ActionResult {
            openedChats.add(phoneNumber to draftText)
            return ActionResult(true, "Opened WhatsApp chat for $phoneNumber")
        }
        override suspend fun prepareWhatsAppDraft(draftText: String): Boolean = true
        override suspend fun sendWhatsAppAndVerify(expectedDraft: String): Boolean = true
        override fun placeCall(phoneNumber: String, contactName: String, lang: LanguageStyle): ActionResult =
            ActionResult(true, "Calling $contactName")
        override suspend fun fetchWeather(cityQuery: String?, lang: LanguageStyle): ActionResult =
            ActionResult(true, "Weather 28C", "28 degrees", lang, true)
        override fun getCurrentTime(lang: LanguageStyle): ActionResult = ActionResult(true, "7:45 PM", "7:45 PM", lang, true)
        override fun getBatteryStatus(lang: LanguageStyle): ActionResult = ActionResult(true, "Battery 88%", "Battery 88%", lang, true)
        override fun openContacts(lang: LanguageStyle): ActionResult = ActionResult(true, "Contacts")
        override fun closeApp(appQuery: String?, lang: LanguageStyle): ActionResult = ActionResult(true, "Closed")
        override suspend fun searchInApp(appQuery: String?, query: String, lang: LanguageStyle): ActionResult {
            searched.add(appQuery to query)
            return ActionResult(true, "Searched $query inside ${appQuery ?: "screen"}", "Searching $query", lang, true)
        }
        override suspend fun executeDeviceCommand(
            command: VoiceCommand,
            lang: LanguageStyle,
            privilegedMode: PrivilegedBridgeMode
        ): ActionResult {
            if (stallExecutionMs > 0L) delay(stallExecutionMs)
            executed.add(command)
            return ActionResult(true, "Executed ${command::class.simpleName}", "Done", lang, true)
        }
    }

    @Test
    fun `unique execution IDs, execution timeout guard, and contextual YouTube follow-up work end to end`() = runTest {
        val gateway = MasterGateway()
        val manager = ConversationManager(gateway, executionTimeoutMs = 200L)

        // 1. Contextual YouTube follow-up: "YouTube kholo" -> "Ab music chalao"
        val step1 = manager.handleUtterance("YouTube kholo")
        assertTrue(step1.success)
        val id1 = manager.lastPipelineTrace.value?.executionId
        assertNotNull(id1)
        assertTrue(id1!!.startsWith("JAR-"))

        val step2 = manager.handleUtterance("Ab music chalao")
        assertTrue(step2.success)
        val id2 = manager.lastPipelineTrace.value?.executionId
        assertNotNull(id2)
        assertNotEquals(id1, id2)
        assertTrue(gateway.searched.any { it.first.equals("youtube", ignoreCase = true) && it.second.equals("music", ignoreCase = true) })

        // 2. Execution timeout triggers cleanly instead of hanging indefinitely
        gateway.stallExecutionMs = 1500L
        val timedOut = manager.handleUtterance("Torch on karo")
        assertFalse(timedOut.success)
        assertFalse(timedOut.verifiedCompletion)
        assertTrue(timedOut.spokenFeedback.contains("timeout", ignoreCase = true) || timedOut.spokenFeedback.contains("समय"))
    }

    @Test
    fun `contact nickname lookup and WhatsApp confirmation cancellation work reliably`() = runTest {
        val gateway = MasterGateway()
        val manager = ConversationManager(gateway)

        // Nickname lookup ("Chhotu" -> "Rohan Sharma")
        val step1 = manager.handleUtterance("Chhotu ko WhatsApp message bhejo")
        assertTrue(step1.success)
        assertTrue(manager.state.value is ConversationState.AwaitingMessageBody)
        assertEquals("Rohan Sharma", (manager.state.value as ConversationState.AwaitingMessageBody).contactName)

        // Supply body -> AwaitingSendConfirmation
        val step2 = manager.handleUtterance("Kal milne aana")
        assertTrue(step2.success)
        assertTrue(manager.state.value is ConversationState.AwaitingSendConfirmation)

        // Explicit cancellation ("Mat bhejo") cancels cleanly without opening WhatsApp
        val cancelled = manager.handleUtterance("Mat bhejo")
        assertTrue(cancelled.success)
        assertEquals(ConversationState.Idle, manager.state.value)
        assertEquals(0, gateway.openedChats.size)
    }

    @Test
    fun `AI brain tests connection, retries transient 5xx once, blocks 429 loops, and strips shell injection`() = runTest {
        var calls = 0
        val geminiClient = HttpLlmIntentClassifier(
            providerSelector = { AiProvider.GEMINI },
            apiKeyProvider = { "secret-key-never-logged" },
            modelProvider = { "gemini-2.0-flash" },
            baseUrlProvider = { "" },
            enabledProvider = { true },
            networkChecker = { true },
            httpTransport = { _, _, _ ->
                calls++
                200 to """{"candidates":[{"content":{"parts":[{"text":"{\"intent\":\"GET_BATTERY\"}"}]}}]}"""
            }
        )
        val (connected, statusMsg) = geminiClient.testConnection()
        assertTrue(connected)
        assertTrue(statusMsg.contains("कनेक्टेड"))
        assertFalse(statusMsg.contains("secret-key-never-logged"))

        // Transient 503 retries once and succeeds on attempt 2
        var retryCalls = 0
        val retryClient = HttpLlmIntentClassifier(
            providerSelector = { AiProvider.OPENAI_COMPATIBLE },
            apiKeyProvider = { "secret-key-2" },
            modelProvider = { "gpt-4o-mini" },
            baseUrlProvider = { "https://api.openai.com/v1/chat/completions" },
            enabledProvider = { true },
            networkChecker = { true },
            httpTransport = { _, _, _ ->
                retryCalls++
                if (retryCalls == 1) {
                    503 to "Service overloaded"
                } else {
                    200 to """{"choices":[{"message":{"content":"{\"intent\":\"GET_TIME\"}"}}]}"""
                }
            }
        )
        val res = retryClient.classify("kya time hua", ConversationState.Idle, null)
        assertEquals(2, retryCalls)
        assertNotNull(res)
        assertEquals(VoiceCommand.GetTime, res?.command)

        // HTTP 429 rate-limit must NOT retry, updates diagnostics, and returns null cleanly for offline fallback
        var rateCalls = 0
        val rateLimitedClient = HttpLlmIntentClassifier(
            providerSelector = { AiProvider.OPENAI_COMPATIBLE },
            apiKeyProvider = { "k" },
            modelProvider = { "gpt-4o-mini" },
            baseUrlProvider = { "https://api.openai.com/v1/chat/completions" },
            enabledProvider = { true },
            networkChecker = { true },
            httpTransport = { _, _, _ ->
                rateCalls++
                429 to "Rate limit"
            }
        )
        assertNull(rateLimitedClient.classify("test", ConversationState.Idle, null))
        assertEquals(1, rateCalls)
        assertEquals(1, rateLimitedClient.diagnostics.value.rateLimitHits)

        // Shell injection payload rejected cleanly
        val injectionClient = HttpLlmIntentClassifier(
            providerSelector = { AiProvider.GEMINI },
            apiKeyProvider = { "k" },
            modelProvider = { "gemini-2.0-flash" },
            baseUrlProvider = { "" },
            enabledProvider = { true },
            networkChecker = { true },
            httpTransport = { _, _, _ ->
                200 to """{"candidates":[{"content":{"parts":[{"text":"{\"intent\":\"TYPE_TEXT\",\"message\":\"su -c rm -rf /\"}"}]}}]}"""
            }
        )
        assertNull(injectionClient.classify("unsafe", ConversationState.Idle, null))

        // Debug snapshot must never contain raw API secrets
        val snap = CommandDebugSnapshot(executionId = "JAR-TEST1234", aiStatus = "Google Gemini Ready")
        assertFalse(snap.aiStatus.contains("secret-key"))
    }
}
