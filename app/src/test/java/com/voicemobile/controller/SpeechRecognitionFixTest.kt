package com.voicemobile.controller

import com.voicemobile.controller.domain.model.AssistantGateway
import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.parser.ContactEntry
import com.voicemobile.controller.domain.parser.ConversationManager
import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.voice.VoiceErrorCategory
import com.voicemobile.controller.voice.VoiceLanguage
import com.voicemobile.controller.voice.VoiceSessionStateMachine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechRecognitionFixTest {

    private class NoOpGateway : AssistantGateway {
        val executed = mutableListOf<VoiceCommand>()
        override fun hasContactsPermission(): Boolean = true
        override suspend fun findContact(query: String): ContactEntry? = null
        override suspend fun findMatchingContacts(query: String): List<ContactEntry> = emptyList()
        override fun isWhatsAppInstalled(): Boolean = true
        override fun openWhatsAppChat(phoneNumber: String, draftText: String?): ActionResult = ActionResult(true, "Opened")
        override suspend fun prepareWhatsAppDraft(draftText: String): Boolean = true
        override suspend fun sendWhatsAppAndVerify(expectedDraft: String): Boolean = true
        override fun placeCall(phoneNumber: String, contactName: String, lang: LanguageStyle): ActionResult = ActionResult(true, "Called")
        override suspend fun fetchWeather(cityQuery: String?, lang: LanguageStyle): ActionResult = ActionResult(true, "27C", "27C", lang, true)
        override fun getCurrentTime(lang: LanguageStyle): ActionResult = ActionResult(true, "7:30 PM", "7:30 PM", lang, true)
        override fun getBatteryStatus(lang: LanguageStyle): ActionResult = ActionResult(true, "80%", "80%", lang, true)
        override fun openContacts(lang: LanguageStyle): ActionResult = ActionResult(true, "Contacts")
        override fun closeApp(appQuery: String?, lang: LanguageStyle): ActionResult = ActionResult(true, "Closed")
        override suspend fun searchInApp(appQuery: String?, query: String, lang: LanguageStyle): ActionResult = ActionResult(true, "Searched")
        override suspend fun executeDeviceCommand(
            command: VoiceCommand,
            lang: LanguageStyle,
            privilegedMode: PrivilegedBridgeMode
        ): ActionResult {
            executed.add(command)
            return ActionResult(true, "Executed ${command::class.simpleName}", "Done", lang, true)
        }
    }

    @Test
    fun `test microphone permission enforcement and fatal loop prevention`() {
        val sm = VoiceSessionStateMachine()
        val permReport = sm.classifySpeechError(VoiceSessionStateMachine.ERR_INSUFFICIENT_PERMISSIONS, isOnline = true)
        assertEquals(VoiceErrorCategory.PERMISSION, permReport.category)
        assertTrue(permReport.isFatal)
        assertFalse(sm.canAutoRecoverSingleShot(permReport.category))
        assertNull(sm.nextContinuousRestartDelayMs(permReport.category, isOnline = true))
    }

    @Test
    fun `test Hindi, English, and Hinglish language tags and empty transcript filtering`() = runTest {
        val sm = VoiceSessionStateMachine()
        assertEquals("hi-IN", sm.selectRecognitionTag(VoiceLanguage.HINDI, minimalFallback = false))
        assertEquals("en-IN", sm.selectRecognitionTag(VoiceLanguage.HINGLISH, minimalFallback = false))
        assertEquals("en-IN", sm.selectRecognitionTag(VoiceLanguage.AUTO_DETECT, minimalFallback = false))
        assertEquals("en-US", sm.selectRecognitionTag(VoiceLanguage.ENGLISH_US, minimalFallback = false))
        assertEquals("hi-IN", sm.selectRecognitionTag(VoiceLanguage.HINDI, minimalFallback = true))

        // Empty or whitespace transcripts must NEVER be accepted or sent to AI/commands
        assertFalse(sm.acceptTranscript(""))
        assertFalse(sm.acceptTranscript("   \n  "))

        val gateway = NoOpGateway()
        val manager = ConversationManager(gateway)

        // Hindi
        val hiRes = manager.handleUtterance("यूट्यूब खोलो")
        assertTrue(hiRes.success)
        assertTrue(gateway.executed.last() is VoiceCommand.OpenApp)

        // English
        val enRes = manager.handleUtterance("Open WhatsApp")
        assertTrue(enRes.success)
        assertTrue(gateway.executed.last() is VoiceCommand.OpenApp)

        // Hinglish (Romanized Hindi + English)
        val hgRes = manager.handleUtterance("Chrome kholo aur volume badhao")
        assertTrue(hgRes.success)
    }

    @Test
    fun `test repeated voice commands deduplication, double-tap guard, and recovery`() {
        var now = 10_000L
        val sm = VoiceSessionStateMachine(clock = { now })

        // Double tap guard blocks simultaneous recognition starts within 280ms
        val t1 = sm.beginUserStartAttempt()
        assertNotNull(t1)
        now += 100L
        assertNull(sm.beginUserStartAttempt())

        // Duplicate identical transcript within 1600ms is suppressed
        assertTrue(sm.acceptTranscript("WhatsApp kholo"))
        now += 700L
        assertFalse(sm.acceptTranscript("whatsapp kholo"))

        // Same spoken command AFTER cooldown executes normally
        now += 1500L
        assertTrue(sm.acceptTranscript("WhatsApp kholo"))
    }

    @Test
    fun `test internet disconnection halts infinite restarts and reconnection resumes cleanly`() {
        val sm = VoiceSessionStateMachine()

        // Disconnected network classifies offline clearly and stops continuous restarts (no infinite loop)
        val offlineNet = sm.classifySpeechError(VoiceSessionStateMachine.ERR_NETWORK, isOnline = false)
        assertEquals(VoiceErrorCategory.NETWORK, offlineNet.category)
        assertTrue(offlineNet.title.contains("Disconnected"))
        assertNull(sm.nextContinuousRestartDelayMs(offlineNet.category, isOnline = false))

        // Once reconnected, transient network timeout can retry up to MAX_NETWORK_RETRIES then caps
        val smOnline = VoiceSessionStateMachine()
        val onlineTimeout = smOnline.classifySpeechError(VoiceSessionStateMachine.ERR_NETWORK_TIMEOUT, isOnline = true)
        assertNotNull(smOnline.nextContinuousRestartDelayMs(onlineTimeout.category, isOnline = true))
        assertNotNull(smOnline.nextContinuousRestartDelayMs(onlineTimeout.category, isOnline = true))
        assertNull(smOnline.nextContinuousRestartDelayMs(onlineTimeout.category, isOnline = true))
    }

    @Test
    fun `test recovery after speech client errors, stale binder tokens, and error deduplication`() {
        var now = 50_000L
        val sm = VoiceSessionStateMachine(clock = { now })

        // Session 1 starts -> then user cancels or restarts Session 2
        val oldToken = sm.beginUserStartAttempt()!!
        now += 500L
        val activeToken = sm.beginUserStartAttempt()!!
        assertFalse(sm.isTokenActive(oldToken))
        assertTrue(sm.isTokenActive(activeToken))

        // First ERROR_CLIENT triggers single-shot minimal intent fallback auto-recovery ONCE
        val clientErr = sm.classifySpeechError(VoiceSessionStateMachine.ERR_CLIENT, isOnline = true)
        assertEquals(VoiceErrorCategory.CLIENT_RESET, clientErr.category)
        assertTrue(sm.canAutoRecoverSingleShot(clientErr.category))
        assertTrue(sm.minimalFallbackPreferred)
        // Second time in same tap must NOT loop
        assertFalse(sm.canAutoRecoverSingleShot(clientErr.category))

        // Technical error deduplication prevents repeated identical spam within 5 seconds
        assertTrue(sm.shouldRecordTechnicalError(VoiceErrorCategory.CLIENT_RESET, 5))
        now += 1200L
        assertFalse(sm.shouldRecordTechnicalError(VoiceErrorCategory.CLIENT_RESET, 5))
        now += 4500L
        assertTrue(sm.shouldRecordTechnicalError(VoiceErrorCategory.CLIENT_RESET, 5))

        // Next successful result resets error counters so future commands recover cleanly
        sm.onSuccessfulResult()
        assertEquals(0, sm.consecutiveErrors)
    }
}
