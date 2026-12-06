package com.voicemobile.controller

import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.AssistantGateway
import com.voicemobile.controller.domain.model.CommandAlias
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.ExtractedEntities
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.SafeAliasTarget
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.parser.ContactEntry
import com.voicemobile.controller.domain.parser.ContactMatcher
import com.voicemobile.controller.domain.parser.ConversationManager
import com.voicemobile.controller.domain.parser.InMemoryAliasStore
import com.voicemobile.controller.domain.parser.IntentLlmClient
import com.voicemobile.controller.domain.parser.SemanticParseResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationManagerTest {

    private class FakeGateway : AssistantGateway {
        var contactsGranted = true
        var whatsAppInstalled = true
        var verifySendResult = true
        var internetAvailable = true
        var appLaunchShouldFail = false
        val openedChats = mutableListOf<Pair<String, String?>>()
        val placedCalls = mutableListOf<String>()
        val searchedQueries = mutableListOf<Pair<String?, String>>()

        var contacts = listOf(
            ContactEntry("Suraj Bhai", "+919876543210"),
            ContactEntry("Papa", "+919811112222")
        )

        override fun hasContactsPermission(): Boolean = contactsGranted

        override suspend fun findContact(query: String): ContactEntry? =
            ContactMatcher.findBestMatch(query, contacts)

        override suspend fun findMatchingContacts(query: String): List<ContactEntry> =
            ContactMatcher.findAllMatches(query, contacts)

        override fun isWhatsAppInstalled(): Boolean = whatsAppInstalled

        override fun openWhatsAppChat(phoneNumber: String, draftText: String?): ActionResult {
            openedChats.add(phoneNumber to draftText)
            return ActionResult(true, "Opened WhatsApp chat")
        }

        override suspend fun prepareWhatsAppDraft(draftText: String): Boolean = true

        override suspend fun sendWhatsAppAndVerify(expectedDraft: String): Boolean = verifySendResult

        override fun placeCall(phoneNumber: String, contactName: String, lang: LanguageStyle): ActionResult {
            placedCalls.add(phoneNumber)
            return ActionResult(true, "Call initiated", "Calling $contactName", lang, verifiedCompletion = true)
        }

        override suspend fun fetchWeather(cityQuery: String?, lang: LanguageStyle): ActionResult {
            return if (!internetAvailable) {
                ActionResult(false, "इंटरनेट कनेक्शन उपलब्ध नहीं है।", "इंटरनेट कनेक्शन उपलब्ध नहीं है।", lang, false)
            } else {
                ActionResult(true, "28°C clear", "28 degrees", lang, true)
            }
        }

        override fun getCurrentTime(lang: LanguageStyle): ActionResult =
            ActionResult(true, "12:00 PM", "12:00 PM", lang, true)

        override fun getBatteryStatus(lang: LanguageStyle): ActionResult =
            ActionResult(true, "Battery: 75%", "Sir, aapke phone ki battery 75% hai.", lang, true)

        override fun openContacts(lang: LanguageStyle): ActionResult =
            ActionResult(true, "Opened Contacts", "Opening Contacts", lang, true)

        override fun closeApp(appQuery: String?, lang: LanguageStyle): ActionResult =
            ActionResult(true, "Moved $appQuery to background", "Returning home", lang, true)

        override suspend fun searchInApp(appQuery: String?, query: String, lang: LanguageStyle): ActionResult {
            searchedQueries.add(appQuery to query)
            return ActionResult(true, "Searching $appQuery for $query", "Searching", lang, true)
        }

        override suspend fun executeDeviceCommand(
            command: VoiceCommand,
            lang: LanguageStyle,
            privilegedMode: PrivilegedBridgeMode
        ): ActionResult {
            if (command is VoiceCommand.OpenApp && appLaunchShouldFail) {
                return ActionResult(false, "Could not find ${command.appQuery}", "Not found", lang, false)
            }
            return ActionResult(true, "Executed $command", "Done", lang, true)
        }
    }

    @Test
    fun `multi-turn WhatsApp flow remembers contact, confirms, opens WhatsApp, and verifies send`() = runTest {
        val gateway = FakeGateway()
        val manager = ConversationManager(gateway)
        val announcements = mutableListOf<String>()

        val step1 = manager.handleUtterance("Suraj bhai ko message bhejo.")
        assertTrue(step1.success)
        assertEquals(LanguageStyle.HINGLISH, step1.detectedLanguage)
        assertTrue(manager.state.value is ConversationState.AwaitingMessageBody)

        val step2 = manager.handleUtterance("Main ghar aa raha hun.")
        assertTrue(step2.success)
        assertTrue(manager.state.value is ConversationState.AwaitingSendConfirmation)
        assertTrue(step2.spokenFeedback.contains("Main ghar aa raha hun"))

        val step3 = manager.handleUtterance("Haan.", onAnnounce = { msg, _ -> announcements.add(msg) })
        assertTrue(step3.success)
        assertTrue(step3.verifiedCompletion)
        assertEquals(1, gateway.openedChats.size)
        assertEquals("Main ghar aa raha hun", gateway.openedChats.first().second)
        assertTrue(announcements.any { it.contains("WhatsApp") })
        assertEquals(ConversationState.Idle, manager.state.value)
    }

    @Test
    fun `honestly reports when WhatsApp send cannot be verified`() = runTest {
        val gateway = FakeGateway().apply { verifySendResult = false }
        val manager = ConversationManager(gateway)

        manager.handleUtterance("Suraj bhai ko message karo.")
        manager.handleUtterance("Main ghar aa raha hoon.")
        val sendAttempt = manager.handleUtterance("Haan bhej do")

        assertTrue(sendAttempt.success) // chat opened with prefill
        assertFalse(sendAttempt.verifiedCompletion) // send NOT claimed verified!
        assertFalse(sendAttempt.spokenFeedback.contains("भेज दिया गया है"))
        assertTrue(sendAttempt.spokenFeedback.contains("Send"))
    }

    @Test
    fun `duplicate contacts trigger disambiguation and selection continues flow`() = runTest {
        val gateway = FakeGateway().apply {
            contacts = listOf(
                ContactEntry("Suraj Verma", "+919800000001"),
                ContactEntry("Suraj Sharma", "+919800000002")
            )
        }
        val manager = ConversationManager(gateway)

        val step1 = manager.handleUtterance("Suraj ko WhatsApp message bhejo")
        assertTrue(step1.success)
        assertTrue(manager.state.value is ConversationState.AwaitingContactChoice)
        assertTrue(step1.spokenFeedback.contains("Suraj Verma"))
        assertTrue(step1.spokenFeedback.contains("Suraj Sharma"))

        val step2 = manager.handleUtterance("2")
        assertTrue(step2.success)
        val bodyState = manager.state.value as ConversationState.AwaitingMessageBody
        assertEquals("Suraj Sharma", bodyState.contactName)
    }

    @Test
    fun `missing recipient asks who to message and preserves pending text`() = runTest {
        val gateway = FakeGateway()
        val manager = ConversationManager(gateway)

        val step1 = manager.handleUtterance("Send a message saying I am late")
        assertTrue(step1.success)
        assertTrue(manager.state.value is ConversationState.AwaitingRecipient)

        val step2 = manager.handleUtterance("Suraj bhai")
        assertTrue(step2.success)
        val confirmState = manager.state.value as ConversationState.AwaitingSendConfirmation
        assertEquals("Suraj Bhai", confirmState.contactName)
        assertEquals("I am late", confirmState.messageText)
    }

    @Test
    fun `error recovery preserves pending conversation context on gibberish`() = runTest {
        val gateway = FakeGateway()
        val manager = ConversationManager(gateway)

        manager.handleUtterance("Suraj ko call karo.")
        assertTrue(manager.state.value is ConversationState.AwaitingCallConfirmation)

        val unclear = manager.handleUtterance("blabla xyz random")
        assertFalse(unclear.success)
        assertTrue(manager.state.value is ConversationState.AwaitingCallConfirmation)
    }

    @Test
    fun `missing contacts permission emits callback and polite guidance`() = runTest {
        val gateway = FakeGateway().apply { contactsGranted = false }
        val manager = ConversationManager(gateway)
        var requestedPerm: String? = null

        val res = manager.handleUtterance(
            "Suraj ko call karo",
            onPermissionRequired = { requestedPerm = it }
        )
        assertFalse(res.success)
        assertEquals("READ_CONTACTS", requestedPerm)
        assertTrue(res.spokenFeedback.contains("Contacts"))
    }

    @Test
    fun `offline weather and failed app launch report honestly`() = runTest {
        val gateway = FakeGateway().apply {
            internetAvailable = false
            appLaunchShouldFail = true
        }
        val manager = ConversationManager(gateway)

        val weather = manager.handleUtterance("Mujhe weather batao")
        assertFalse(weather.success)
        assertTrue(weather.spokenFeedback.contains("इंटरनेट"))

        val app = manager.handleUtterance("Open NonExistentApp")
        assertFalse(app.success)
    }

    @Test
    fun `learned alias and optional LLM fallback integrate cleanly in pipeline`() = runTest {
        val gateway = FakeGateway()
        val aliasStore = InMemoryAliasStore(
            listOf(CommandAlias("1", "batti jala", SafeAliasTarget.TORCH_ON))
        )
        val fakeLlm = object : IntentLlmClient {
            override fun isConfigured(): Boolean = true
            override suspend fun classify(
                transcript: String,
                conversationState: ConversationState,
                lastContactName: String?
            ): SemanticParseResult {
                return SemanticParseResult(
                    VoiceCommand.GetBatteryStatus,
                    ExtractedEntities("GetBatteryStatus", "get_battery", source = "AI Model (test)")
                )
            }
        }
        val manager = ConversationManager(gateway, aliasStore, fakeLlm)

        val aliasRes = manager.handleUtterance("batti jala")
        assertTrue(aliasRes.success)
        assertEquals("Learned Alias", manager.lastPipelineTrace.value?.entities?.source)

        val llmRes = manager.handleUtterance("how much juice is left in this device")
        assertTrue(llmRes.success)
        assertNotNull(manager.lastPipelineTrace.value)
        assertEquals("AI Model (test)", manager.lastPipelineTrace.value?.entities?.source)
    }

    @Test
    fun `missing recipient triggers AwaitingRecipient for message bhejo and call karna hai`() = runTest {
        val gateway = FakeGateway()
        val manager = ConversationManager(gateway)

        val msgNoRecipient = manager.handleUtterance("Message bhejo")
        assertTrue(msgNoRecipient.success)
        assertTrue(manager.state.value is ConversationState.AwaitingRecipient)

        manager.resetConversation()
        val callNoRecipient = manager.handleUtterance("Call karna hai")
        assertTrue(callNoRecipient.success)
        assertTrue(manager.state.value is ConversationState.AwaitingRecipient)
    }

    @Test
    fun `raw phone number call skips contacts lookup and stale context expires after TTL`() = runTest {
        var now = 1000L
        val gateway = FakeGateway().apply { contactsGranted = false }
        val manager = ConversationManager(gateway, contextTtlMillis = 120_000L, clock = { now })

        val rawCall = manager.handleUtterance("Call 9876543210")
        assertTrue(rawCall.success)
        assertTrue(manager.state.value is ConversationState.AwaitingCallConfirmation)

        // Advance time beyond 2 minute TTL -> pending confirmation should expire cleanly
        now += 150_000L
        val lateYes = manager.handleUtterance("Yes")
        assertFalse(lateYes.success)
        assertEquals(ConversationState.Idle, manager.state.value)
    }

    @Test
    fun `switching to a major new task clears stale message body context`() = runTest {
        val gateway = FakeGateway()
        val manager = ConversationManager(gateway)

        manager.handleUtterance("Suraj bhai ko message bhejo")
        assertTrue(manager.state.value is ConversationState.AwaitingMessageBody)

        manager.handleUtterance("Open YouTube")
        assertEquals(ConversationState.Idle, manager.state.value)
    }

    @Test
    fun `voice command learning stores safe alias and executes it`() = runTest {
        val gateway = FakeGateway()
        val store = InMemoryAliasStore()
        val manager = ConversationManager(gateway, aliasStore = store)

        val learnRes = manager.handleUtterance("Jab main bolun batti jala to torch on karo")
        assertTrue(learnRes.success)
        assertEquals(1, store.getAliases().size)

        val runRes = manager.handleUtterance("batti jala")
        assertTrue(runRes.success)
        assertEquals("Learned Alias", manager.lastPipelineTrace.value?.entities?.source)
    }
}
