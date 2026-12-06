package com.voicemobile.controller

import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.AssistantGateway
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.parser.ContactEntry
import com.voicemobile.controller.domain.parser.ConversationManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationManagerTest {

    private class FakeGateway : AssistantGateway {
        var contactsGranted = true
        var whatsAppInstalled = true
        var verifySendResult = true
        val openedChats = mutableListOf<Pair<String, String?>>()
        val draftedTexts = mutableListOf<String>()
        val placedCalls = mutableListOf<String>()

        private val contacts = listOf(
            ContactEntry("Suraj Bhai", "+919876543210"),
            ContactEntry("Papa", "+919811112222")
        )

        override fun hasContactsPermission(): Boolean = contactsGranted

        override fun findContact(query: String): ContactEntry? {
            return contacts.firstOrNull {
                it.displayName.contains(query.replace("bhai", "", ignoreCase = true).trim(), ignoreCase = true)
            }
        }

        override fun isWhatsAppInstalled(): Boolean = whatsAppInstalled

        override fun openWhatsAppChat(phoneNumber: String, draftText: String?): ActionResult {
            openedChats.add(phoneNumber to draftText)
            return ActionResult(true, "Opened WhatsApp chat")
        }

        override suspend fun prepareWhatsAppDraft(draftText: String): Boolean {
            draftedTexts.add(draftText)
            return true
        }

        override suspend fun sendWhatsAppAndVerify(expectedDraft: String): Boolean = verifySendResult

        override fun placeCall(phoneNumber: String, contactName: String, lang: LanguageStyle): ActionResult {
            placedCalls.add(phoneNumber)
            return ActionResult(true, "Call initiated", "Calling $contactName", lang, verifiedCompletion = true)
        }

        override suspend fun fetchWeather(cityQuery: String?, lang: LanguageStyle): ActionResult {
            return ActionResult(true, "28°C clear", "28 degrees", lang, verifiedCompletion = true)
        }

        override fun getCurrentTime(lang: LanguageStyle): ActionResult {
            return ActionResult(true, "12:00 PM", "12:00 PM", lang, verifiedCompletion = true)
        }

        override suspend fun executeDeviceCommand(
            command: VoiceCommand,
            lang: LanguageStyle,
            privilegedMode: PrivilegedBridgeMode
        ): ActionResult {
            return ActionResult(true, "Executed $command", "Done", lang, verifiedCompletion = true)
        }
    }

    @Test
    fun `multi-turn WhatsApp flow remembers contact, announces, confirms, and verifies send`() = runTest {
        val gateway = FakeGateway()
        val manager = ConversationManager(gateway)
        val announcements = mutableListOf<String>()

        val step1 = manager.handleUtterance("Jarvis, Suraj bhai ko WhatsApp message bhejo.") { msg, _ ->
            announcements.add(msg)
        }
        assertTrue(step1.success)
        assertEquals(LanguageStyle.HINGLISH, step1.detectedLanguage)
        assertTrue(announcements.any { it.contains("WhatsApp") })
        assertTrue(manager.state.value is ConversationState.AwaitingMessageBody)

        val step2 = manager.handleUtterance("Likho, main 10 minute mein aa raha hoon.")
        assertTrue(step2.success)
        assertTrue(manager.state.value is ConversationState.AwaitingSendConfirmation)
        assertEquals("main 10 minute mein aa raha hoon", gateway.draftedTexts.single())

        val step3 = manager.handleUtterance("Haan bhej do")
        assertTrue(step3.success)
        assertTrue(step3.verifiedCompletion)
        assertEquals(ConversationState.Idle, manager.state.value)
        assertTrue(step3.spokenFeedback.contains("भेज दिया गया है"))
    }

    @Test
    fun `honestly reports when WhatsApp send cannot be verified`() = runTest {
        val gateway = FakeGateway().apply { verifySendResult = false }
        val manager = ConversationManager(gateway)

        manager.handleUtterance("Suraj bhai ko message karo.")
        manager.handleUtterance("Main ghar aa raha hoon.")
        val sendAttempt = manager.handleUtterance("Yes")

        assertFalse(sendAttempt.success)
        assertFalse(sendAttempt.verifiedCompletion)
        assertFalse(sendAttempt.spokenFeedback.contains("भेज दिया गया है"))
    }

    @Test
    fun `smart calling asks confirmation then announces before placing call`() = runTest {
        val gateway = FakeGateway()
        val manager = ConversationManager(gateway)
        val announcements = mutableListOf<String>()

        val step1 = manager.handleUtterance("Jarvis, Suraj bhai ko call karo.")
        assertTrue(step1.success)
        assertTrue(manager.state.value is ConversationState.AwaitingCallConfirmation)
        assertTrue(gateway.placedCalls.isEmpty())

        val step2 = manager.handleUtterance("Haan laga do") { msg, _ ->
            announcements.add(msg)
        }
        assertTrue(step2.success)
        assertEquals(listOf("+919876543210"), gateway.placedCalls)
        assertTrue(announcements.any { it.contains("कॉल लगाया जा रहा है") })
        assertEquals(ConversationState.Idle, manager.state.value)
    }

    @Test
    fun `english utterance gets english response`() = runTest {
        val gateway = FakeGateway()
        val manager = ConversationManager(gateway)

        val result = manager.handleUtterance("Send a message to Suraj saying I am coming home.")
        assertEquals(LanguageStyle.ENGLISH, result.detectedLanguage)
        assertTrue(result.spokenFeedback.contains("Should I send it"))
        assertTrue(manager.state.value is ConversationState.AwaitingSendConfirmation)
    }

    @Test
    fun `cancel resets pending conversation`() = runTest {
        val gateway = FakeGateway()
        val manager = ConversationManager(gateway)

        manager.handleUtterance("Suraj bhai ko call karo.")
        assertTrue(manager.state.value is ConversationState.AwaitingCallConfirmation)

        val cancelled = manager.handleUtterance("Nahi cancel karo")
        assertTrue(cancelled.success)
        assertEquals(ConversationState.Idle, manager.state.value)
    }
}
