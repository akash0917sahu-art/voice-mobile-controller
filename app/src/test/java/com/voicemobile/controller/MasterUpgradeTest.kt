package com.voicemobile.controller

import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.AssistantGateway
import com.voicemobile.controller.domain.model.BrightnessAction
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.MediaAction
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.parser.ContactEntry
import com.voicemobile.controller.domain.parser.ContactMatcher
import com.voicemobile.controller.domain.parser.ConversationManager
import com.voicemobile.controller.domain.parser.JarvisNotificationItem
import com.voicemobile.controller.domain.parser.NotificationSummarizer
import com.voicemobile.controller.domain.parser.SemanticIntentAnalyzer
import com.voicemobile.controller.domain.parser.TextNormalizer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterUpgradeTest {

    private class RecordingGateway : AssistantGateway {
        val executedCommands = mutableListOf<VoiceCommand>()
        var notificationsEnabled = true
        var sampleNotifications = emptyList<JarvisNotificationItem>()
        private val contacts = listOf(
            ContactEntry("Suraj Bhai", "+919876543210"),
            ContactEntry("Bhai", "+919822223333"),
            ContactEntry("Ankit Sharma", "+919833334444"),
            ContactEntry("Behen", "+919844445555")
        )

        override fun hasContactsPermission(): Boolean = true
        override suspend fun findContact(query: String): ContactEntry? = ContactMatcher.findBestMatch(query, contacts)
        override suspend fun findMatchingContacts(query: String): List<ContactEntry> = ContactMatcher.findAllMatches(query, contacts)
        override fun isWhatsAppInstalled(): Boolean = true
        override fun openWhatsAppChat(phoneNumber: String, draftText: String?): ActionResult =
            ActionResult(true, "Opened WhatsApp")
        override suspend fun prepareWhatsAppDraft(draftText: String): Boolean = true
        override suspend fun sendWhatsAppAndVerify(expectedDraft: String): Boolean = true
        override fun placeCall(phoneNumber: String, contactName: String, lang: LanguageStyle): ActionResult =
            ActionResult(true, "Calling $contactName")
        override suspend fun fetchWeather(cityQuery: String?, lang: LanguageStyle): ActionResult =
            ActionResult(true, "29°C clear")
        override fun getCurrentTime(lang: LanguageStyle): ActionResult = ActionResult(true, "2:30 PM")
        override fun getBatteryStatus(lang: LanguageStyle): ActionResult = ActionResult(true, "85%")
        override fun openContacts(lang: LanguageStyle): ActionResult = ActionResult(true, "Contacts")
        override fun closeApp(appQuery: String?, lang: LanguageStyle): ActionResult = ActionResult(true, "Closed")
        override suspend fun searchInApp(appQuery: String?, query: String, lang: LanguageStyle): ActionResult =
            ActionResult(true, "Searching $query")

        override fun readNotifications(filterApp: String?, lang: LanguageStyle): ActionResult {
            if (!notificationsEnabled) return super.readNotifications(filterApp, lang)
            return NotificationSummarizer.summarize(sampleNotifications, filterApp, lang)
        }

        override suspend fun executeDeviceCommand(
            command: VoiceCommand,
            lang: LanguageStyle,
            privilegedMode: PrivilegedBridgeMode
        ): ActionResult {
            executedCommands.add(command)
            return ActionResult(true, "Executed ${command::class.simpleName}", "Done", lang, true)
        }
    }

    @Test
    fun `parses complex Hindi and Hinglish WhatsApp phrasings accurately`() = runTest {
        val cmd1 = SemanticIntentAnalyzer.analyze("WhatsApp खोलकर भाई को Hi भेज दो").command
        assertTrue("Got $cmd1", cmd1 is VoiceCommand.SendWhatsAppMessage)
        val wa1 = cmd1 as VoiceCommand.SendWhatsAppMessage
        assertEquals("भाई", wa1.contactQuery)
        assertEquals("Hi", wa1.messageText)

        val cmd2 = SemanticIntentAnalyzer.analyze("सूरज को WhatsApp पर एक मैसेज करना है").command
        assertTrue("Got $cmd2", cmd2 is VoiceCommand.SendWhatsAppMessage)
        val wa2 = cmd2 as VoiceCommand.SendWhatsAppMessage
        assertEquals("सूरज", wa2.contactQuery)
    }

    @Test
    fun `parses all new utility, clock, media, brightness, maps, and notification intents`() {
        assertEquals(VoiceCommand.GetDate, SemanticIntentAnalyzer.analyze("Aaj ki tarikh kya hai?").command)
        assertEquals(VoiceCommand.GetDate, SemanticIntentAnalyzer.analyze("What is today's date?").command)

        val alarmAm = SemanticIntentAnalyzer.analyze("Subah 7:30 baje ka alarm lagao").command as VoiceCommand.SetAlarm
        assertEquals(7, alarmAm.hour24)
        assertEquals(30, alarmAm.minute)

        val alarmPm = SemanticIntentAnalyzer.analyze("Set alarm for 6 PM").command as VoiceCommand.SetAlarm
        assertEquals(18, alarmPm.hour24)
        assertEquals(0, alarmPm.minute)

        val timer = SemanticIntentAnalyzer.analyze("5 minute ka timer lagao").command as VoiceCommand.SetTimer
        assertEquals(300, timer.durationSeconds)

        val reminder = SemanticIntentAnalyzer.analyze("Kal 5 baje meeting ka reminder lagao").command
        assertTrue(reminder is VoiceCommand.SetReminder)

        val brightSet = SemanticIntentAnalyzer.analyze("Brightness 75% karo").command as VoiceCommand.Brightness
        assertEquals(BrightnessAction.SET, brightSet.action)
        assertEquals(75, brightSet.levelPercent)
        assertEquals(
            BrightnessAction.AUTO,
            (SemanticIntentAnalyzer.analyze("Auto brightness on karo").command as VoiceCommand.Brightness).action
        )

        assertEquals(
            MediaAction.PLAY,
            (SemanticIntentAnalyzer.analyze("Gaana chalao").command as VoiceCommand.MediaControl).action
        )
        assertEquals(
            MediaAction.PAUSE,
            (SemanticIntentAnalyzer.analyze("Music pause karo").command as VoiceCommand.MediaControl).action
        )
        assertEquals(
            MediaAction.NEXT,
            (SemanticIntentAnalyzer.analyze("Next song").command as VoiceCommand.MediaControl).action
        )

        val maps = SemanticIntentAnalyzer.analyze("Taj Mahal ka rasta dikhao").command as VoiceCommand.NavigateMaps
        assertTrue(maps.destination.equals("Taj Mahal", ignoreCase = true))

        val notif = SemanticIntentAnalyzer.analyze("WhatsApp notifications padho").command as VoiceCommand.ReadNotifications
        assertEquals("WhatsApp", notif.filterApp)
    }

    @Test
    fun `executes compound multi-action commands in sequence`() = runTest {
        val gateway = RecordingGateway()
        val manager = ConversationManager(gateway)

        val res = manager.handleUtterance("Torch on karo aur volume badhao")
        assertTrue(res.success)
        assertEquals(2, gateway.executedCommands.size)
        assertEquals(VoiceCommand.Torch(true), gateway.executedCommands[0])
        assertEquals(VoiceCommand.Volume(com.voicemobile.controller.domain.model.VolumeAction.UP), gateway.executedCommands[1])
    }

    @Test
    fun `wake word gate ignores background speech and opens active window after JARVIS`() = runTest {
        var now = 1_000_000L
        val gateway = RecordingGateway()
        val manager = ConversationManager(gateway, clock = { now })

        // Background speech ignored when wake word gate is active
        val ignored = manager.handleUtterance(
            rawTranscript = "Cricket match chal raha hai",
            requireWakeWord = true,
            fromVoiceInput = true
        )
        assertTrue(ignored.ignored)
        assertTrue(gateway.executedCommands.isEmpty())

        // Wake word activates JARVIS window
        assertTrue(TextNormalizer.isPureWakeWord("Hey Jarvis"))
        val woke = manager.handleUtterance(
            rawTranscript = "Jarvis",
            requireWakeWord = true,
            fromVoiceInput = true
        )
        assertFalse(woke.ignored)
        assertTrue(woke.success)

        // Follow-up command within active window succeeds without repeating wake word
        now += 3_000L
        val followUp = manager.handleUtterance(
            rawTranscript = "Battery kitni hai?",
            requireWakeWord = true,
            fromVoiceInput = true
        )
        assertFalse(followUp.ignored)
        assertTrue(followUp.success)
        assertTrue(followUp.message.contains("85%"))
    }

    @Test
    fun `notification reader summarizes WhatsApp alerts while hiding sensitive OTPs`() = runTest {
        val gateway = RecordingGateway()
        gateway.sampleNotifications = listOf(
            JarvisNotificationItem(
                key = "1",
                packageName = "com.whatsapp",
                appLabel = "WhatsApp",
                title = "Suraj",
                text = "Reached home safely",
                postTimeMillis = 2000L,
                isSensitive = false
            ),
            JarvisNotificationItem(
                key = "2",
                packageName = "com.bank.app",
                appLabel = "Bank",
                title = "Security",
                text = "Your OTP is 492811",
                postTimeMillis = 3000L,
                isSensitive = NotificationSummarizer.isSensitiveContent("Security", "Your OTP is 492811", false)
            )
        )
        val manager = ConversationManager(gateway)

        val res = manager.handleUtterance("Notifications padho")
        assertTrue(res.success)
        assertTrue(res.spokenFeedback.contains("Reached home safely"))
        assertFalse("OTP must never be spoken aloud", res.spokenFeedback.contains("492811"))
    }

    @Test
    fun `clear memory resets active context and Hindi contact transliteration matches`() = runTest {
        val gateway = RecordingGateway()
        val manager = ConversationManager(gateway)

        // Start a partial WhatsApp flow (enters AwaitingMessageBody)
        manager.handleUtterance("अंकित को WhatsApp पर एक मैसेज करना है")
        assertTrue(manager.state.value is ConversationState.AwaitingMessageBody)

        // Clear memory resets state & trace
        val cleared = manager.handleUtterance("Memory clear karo")
        assertTrue(cleared.success)
        assertTrue(manager.state.value is ConversationState.Idle)

        // Also check sister relation match
        val sis = gateway.findContact("बहन")
        assertEquals("Behen", sis?.displayName)
        assertNull(manager.lastPipelineTrace.value?.entities?.application?.takeIf { it == "Missing" })
    }
}
