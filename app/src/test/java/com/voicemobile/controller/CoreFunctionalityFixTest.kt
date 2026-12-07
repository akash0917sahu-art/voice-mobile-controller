package com.voicemobile.controller

import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.AssistantGateway
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.NavigationTarget
import com.voicemobile.controller.domain.model.SettingsSection
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.model.VolumeAction
import com.voicemobile.controller.domain.parser.ContactEntry
import com.voicemobile.controller.domain.parser.ContactMatcher
import com.voicemobile.controller.domain.parser.ConversationManager
import com.voicemobile.controller.domain.parser.DevanagariTransliterator
import com.voicemobile.controller.domain.parser.SemanticIntentAnalyzer
import com.voicemobile.controller.ui.CommandDebugSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreFunctionalityFixTest {

    private class CoreFakeGateway : AssistantGateway {
        val executed = mutableListOf<VoiceCommand>()
        val openedChats = mutableListOf<Pair<String, String?>>()
        var callPermissionGranted = true
        var accessibilityServiceEnabled = true

        private val contacts = listOf(
            ContactEntry("Suraj Bhai", "+919876543210"),
            ContactEntry("Amit Kumar", "+919855556666")
        )

        override fun hasContactsPermission(): Boolean = true
        override fun hasCallPermission(): Boolean = callPermissionGranted
        override fun isAccessibilityEnabled(): Boolean = accessibilityServiceEnabled
        override suspend fun findContact(query: String): ContactEntry? = ContactMatcher.findBestMatch(query, contacts)
        override suspend fun findMatchingContacts(query: String): List<ContactEntry> = ContactMatcher.findAllMatches(query, contacts)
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
            ActionResult(true, "Delhi weather: 28°C", "आज का मौसम 28 डिग्री सेल्सियस है।", lang, true)
        override fun getCurrentTime(lang: LanguageStyle): ActionResult =
            ActionResult(true, "4:30 PM", "अभी शाम के 4 बजकर 30 मिनट हुए हैं।", lang, true)
        override fun getBatteryStatus(lang: LanguageStyle): ActionResult =
            ActionResult(true, "Battery 85%", "बैटरी 85 प्रतिशत है।", lang, true)
        override fun openContacts(lang: LanguageStyle): ActionResult =
            ActionResult(true, "Opened Contacts", "कॉन्टैक्ट्स खोल रहा हूँ।", lang, true)
        override fun closeApp(appQuery: String?, lang: LanguageStyle): ActionResult =
            ActionResult(true, "Closed")
        override suspend fun searchInApp(appQuery: String?, query: String, lang: LanguageStyle): ActionResult =
            ActionResult(true, "Searched $query in ${appQuery ?: "screen"}")
        override suspend fun executeDeviceCommand(
            command: VoiceCommand,
            lang: LanguageStyle,
            privilegedMode: PrivilegedBridgeMode
        ): ActionResult {
            executed.add(command)
            val feedback = when (command) {
                is VoiceCommand.OpenApp -> "जी सर, ${command.appQuery} खोल रहा हूँ।"
                is VoiceCommand.Torch -> if (command.enabled != false) "फ्लैशलाइट ऑन कर दी है।" else "फ्लैशलाइट ऑफ कर दी है।"
                is VoiceCommand.Volume -> "वॉल्यूम अपडेट कर दिया गया है।"
                is VoiceCommand.Navigate -> "नेविगेशन पूरा हुआ।"
                else -> "आदेश पूरा हुआ।"
            }
            return ActionResult(true, "Executed ${command::class.simpleName}", feedback, lang, true)
        }
    }

    @Test
    fun `all 15 mandatory voice commands produce valid intents and non-empty spoken feedback`() = runTest {
        val gateway = CoreFakeGateway()

        // 1. Hey JARVIS
        val c1 = SemanticIntentAnalyzer.analyze("Hey JARVIS").command
        assertTrue("Expected WakeOnly for 'Hey JARVIS', got $c1", c1 is VoiceCommand.WakeOnly)

        // 2-5. Core App Launches
        assertEquals(VoiceCommand.OpenApp("whatsapp"), SemanticIntentAnalyzer.analyze("WhatsApp kholo").command)
        assertEquals(VoiceCommand.OpenApp("youtube"), SemanticIntentAnalyzer.analyze("YouTube kholo").command)
        assertEquals(VoiceCommand.OpenApp("chrome"), SemanticIntentAnalyzer.analyze("Chrome kholo").command)
        assertEquals(VoiceCommand.OpenSettings(SettingsSection.GENERAL), SemanticIntentAnalyzer.analyze("Settings kholo").command)

        // 6-7. Torch Control
        assertEquals(VoiceCommand.Torch(true), SemanticIntentAnalyzer.analyze("Torch on karo").command)
        assertEquals(VoiceCommand.Torch(false), SemanticIntentAnalyzer.analyze("Torch off karo").command)

        // 8-9. Volume Control
        assertEquals(VoiceCommand.Volume(VolumeAction.DOWN), SemanticIntentAnalyzer.analyze("Volume kam karo").command)
        assertEquals(VoiceCommand.Volume(VolumeAction.UP), SemanticIntentAnalyzer.analyze("Volume badhao").command)

        // 10-11. Navigation
        assertEquals(VoiceCommand.Navigate(NavigationTarget.HOME), SemanticIntentAnalyzer.analyze("Home screen par jao").command)
        assertEquals(VoiceCommand.Navigate(NavigationTarget.BACK), SemanticIntentAnalyzer.analyze("Back jao").command)

        // 12. Suraj bhai ko message bhejo -> resolves Suraj Bhai and asks for message body
        val manager = ConversationManager(gateway)
        val msgResult = manager.handleUtterance("Suraj bhai ko message bhejo")
        assertTrue(msgResult.success)
        assertTrue(msgResult.spokenFeedback.isNotBlank())
        assertTrue(manager.state.value is ConversationState.AwaitingMessageBody)
        assertEquals("Suraj Bhai", (manager.state.value as ConversationState.AwaitingMessageBody).contactName)

        // Reset before testing 13-15
        manager.clearMemory()

        // 13. Mujhe time batao
        val timeRes = manager.handleUtterance("Mujhe time batao")
        assertTrue(timeRes.success)
        assertTrue(timeRes.spokenFeedback.isNotBlank())
        assertEquals("GetTime", manager.lastPipelineTrace.value?.entities?.intentName)

        // 14. Hello JARVIS
        val helloRes = manager.handleUtterance("Hello JARVIS")
        assertTrue(helloRes.success)
        assertTrue(helloRes.spokenFeedback.isNotBlank())

        // 15. Aaj mausam kaisa hai?
        val weatherRes = manager.handleUtterance("Aaj mausam kaisa hai?")
        assertTrue(weatherRes.success)
        assertTrue(weatherRes.spokenFeedback.isNotBlank())
        assertEquals("GetWeather", manager.lastPipelineTrace.value?.entities?.intentName)
    }

    @Test
    fun `natural Hindi postposition app commands and compound WhatsApp messages parse cleanly`() = runTest {
        val cmdKo = SemanticIntentAnalyzer.analyze("WhatsApp ko open karo").command
        assertEquals(VoiceCommand.OpenApp("whatsapp"), cmdKo)

        val cmdChromeKo = SemanticIntentAnalyzer.analyze("Chrome ko chalu karo").command
        assertEquals(VoiceCommand.OpenApp("chrome"), cmdChromeKo)

        val cmdWakePrefix = SemanticIntentAnalyzer.analyze("JARVIS WhatsApp chalao").command
        assertEquals(VoiceCommand.OpenApp("whatsapp"), cmdWakePrefix)

        // Compound: WhatsApp kholo aur Suraj bhai ko hello bolo -> 2 separate steps
        val steps = SemanticIntentAnalyzer.analyzeCompound("WhatsApp kholo aur Suraj bhai ko hello bolo")
        assertEquals(2, steps.size)
        assertTrue(steps[0].command is VoiceCommand.OpenApp)
        assertEquals("whatsapp", (steps[0].command as VoiceCommand.OpenApp).appQuery)
        assertTrue(steps[1].command is VoiceCommand.SendWhatsAppMessage)
        val waCmd = steps[1].command as VoiceCommand.SendWhatsAppMessage
        assertFalse(waCmd.contactQuery.contains("kholo", ignoreCase = true))
        assertTrue(waCmd.contactQuery.equals("suraj bhai", ignoreCase = true))
        assertEquals("hello", waCmd.messageText)
    }

    @Test
    fun `english fallback transliteration never drops Devanagari text silently`() {
        val hindiLine = "जी सर, WhatsApp सफलतापूर्वक खुल गया है।"
        val spoken = DevanagariTransliterator.transliterate(hindiLine)
        assertTrue(spoken.isNotBlank())
        assertTrue(spoken.contains("WhatsApp"))
        assertFalse(DevanagariTransliterator.containsDevanagari(spoken))

        val debug = CommandDebugSnapshot(
            recognizedText = "WhatsApp kholo",
            detectedLanguage = "HINGLISH",
            detectedIntent = "OpenApp",
            selectedApp = "whatsapp",
            selectedContact = "—",
            actionExecuted = "open_app",
            executionResult = "SUCCESS",
            errorDetails = "None",
            aiStatus = "Offline Local NLU + Knowledge Ready",
            ttsStatus = "Ready (Hindi + English)"
        )
        assertEquals("OpenApp", debug.detectedIntent)
        assertEquals("Ready (Hindi + English)", debug.ttsStatus)
    }

    @Test
    fun `hindi mein jao, WhatsApp chat commands, and permission-aware execution flows work cleanly`() = runTest {
        // 1. All app launch phrasings including "WhatsApp में जाओ" & "Settings में जाओ"
        assertEquals(VoiceCommand.OpenApp("whatsapp"), SemanticIntentAnalyzer.analyze("WhatsApp में जाओ।").command)
        assertEquals(VoiceCommand.OpenApp("whatsapp"), SemanticIntentAnalyzer.analyze("WhatsApp खोलो।").command)
        assertEquals(VoiceCommand.OpenApp("whatsapp"), SemanticIntentAnalyzer.analyze("Open WhatsApp.").command)
        assertEquals(VoiceCommand.OpenApp("whatsapp"), SemanticIntentAnalyzer.analyze("Jarvis WhatsApp chalao.").command)
        assertEquals(VoiceCommand.OpenApp("chrome"), SemanticIntentAnalyzer.analyze("Chrome mein jao").command)
        assertEquals(VoiceCommand.OpenApp("youtube"), SemanticIntentAnalyzer.analyze("Go to YouTube").command)
        assertEquals(VoiceCommand.OpenSettings(SettingsSection.GENERAL), SemanticIntentAnalyzer.analyze("Settings में जाओ।").command)

        val gateway = CoreFakeGateway()
        val manager = ConversationManager(gateway)

        // 2. "Suraj Bhai को WhatsApp पर मैसेज भेजो" does not leak "पर" into body and prompts cleanly
        val waPrompt = manager.handleUtterance("Suraj Bhai को WhatsApp पर मैसेज भेजो।")
        assertTrue(waPrompt.success)
        assertTrue(manager.state.value is ConversationState.AwaitingMessageBody)
        assertEquals("Suraj Bhai", (manager.state.value as ConversationState.AwaitingMessageBody).contactName)
        manager.clearMemory()

        // 3. "WhatsApp पर Suraj Bhai की चैट खोलो" opens Suraj Bhai's WhatsApp chat directly
        val directChat = manager.handleUtterance("WhatsApp पर Suraj Bhai की चैट खोलो।")
        assertTrue(directChat.success)
        assertTrue(directChat.verifiedCompletion)
        assertEquals("+919876543210", gateway.openedChats.last().first)

        // 4. Generic "WhatsApp पर किसी व्यक्ति की चैट खोलो" asks who, then opens selected contact
        val askWho = manager.handleUtterance("WhatsApp पर किसी व्यक्ति की चैट खोलो।")
        assertTrue(askWho.success)
        assertTrue(manager.state.value is ConversationState.AwaitingRecipient)
        val followUpChat = manager.handleUtterance("Suraj Bhai")
        assertTrue(followUpChat.success)
        assertEquals(2, gateway.openedChats.size)

        // 5. "Suraj Bhai को कॉल करो" when CALL_PHONE missing emits permission request and skips false call announcement
        gateway.callPermissionGranted = false
        val requestedPermissions = mutableListOf<String>()
        val announcements = mutableListOf<String>()
        val callAsk = manager.handleUtterance("Suraj Bhai को कॉल करो।")
        assertTrue(callAsk.success)
        assertTrue(manager.state.value is ConversationState.AwaitingCallConfirmation)
        manager.handleUtterance(
            "Haan call karo",
            onAnnounce = { msg, _ -> announcements.add(msg) },
            onPermissionRequired = { perm -> requestedPermissions.add(perm) }
        )
        assertTrue("Expected CALL_PHONE permission prompt", requestedPermissions.contains("CALL_PHONE"))
        assertTrue("Expected no premature calling announcement without CALL_PHONE", announcements.isEmpty())

        // 6. WhatsApp send when Accessibility is disabled requests ACCESSIBILITY and does not claim verified send
        gateway.accessibilityServiceEnabled = false
        manager.clearMemory()
        manager.handleUtterance("Suraj Bhai को WhatsApp पर hello बोलो")
        val waSendNoAcc = manager.handleUtterance(
            "Haan bhej do",
            onPermissionRequired = { perm -> requestedPermissions.add(perm) }
        )
        assertFalse(waSendNoAcc.verifiedCompletion)
        assertTrue("Expected ACCESSIBILITY permission signal", requestedPermissions.contains("ACCESSIBILITY"))

        // 7. Video-reported real phrases & Hindi weather/maps/Devanagari Suraj
        assertEquals(VoiceCommand.GetWeather(null), SemanticIntentAnalyzer.analyze("आज का मौसम बताओ।").command)
        assertEquals(VoiceCommand.OpenApp("google maps"), SemanticIntentAnalyzer.analyze("Google Maps खोलो।").command)
        assertEquals(VoiceCommand.OpenApp("गूगल मैप्स"), SemanticIntentAnalyzer.analyze("गूगल मैप्स खोलो।").command)

        manager.clearMemory()
        val devSurajMsg = manager.handleUtterance("WhatsApp पर सूरज भाई को मैसेज भेजो।")
        assertTrue(devSurajMsg.success)
        assertTrue(manager.state.value is ConversationState.AwaitingMessageBody)
        assertEquals("Suraj Bhai", (manager.state.value as ConversationState.AwaitingMessageBody).contactName)

        // 8. Manual-tap bypasses wake gate (requireWakeWord=false), while passive continuous gates without "JARVIS"
        manager.clearMemory()
        val passiveIgnored = manager.handleUtterance(
            "Suraj bhai ko call karo",
            requireWakeWord = true,
            fromVoiceInput = true
        )
        assertTrue(passiveIgnored.ignored)

        val directTapCall = manager.handleUtterance(
            "Suraj bhai ko call karo",
            requireWakeWord = false,
            fromVoiceInput = true
        )
        assertFalse(directTapCall.ignored)
        assertTrue(directTapCall.success)
        assertTrue(manager.state.value is ConversationState.AwaitingCallConfirmation)
    }
}
