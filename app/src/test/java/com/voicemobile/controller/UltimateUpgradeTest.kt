package com.voicemobile.controller

import com.voicemobile.controller.data.AppThemeMode
import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.data.UserSettings
import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.AssistantGateway
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.SettingsSection
import com.voicemobile.controller.domain.model.TaskCommandAction
import com.voicemobile.controller.domain.model.TaskRepeatRule
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.model.VolumeAction
import com.voicemobile.controller.domain.parser.ContactEntry
import com.voicemobile.controller.domain.parser.ContactMatcher
import com.voicemobile.controller.domain.parser.ConversationManager
import com.voicemobile.controller.domain.parser.InMemoryTaskStore
import com.voicemobile.controller.domain.parser.SemanticIntentAnalyzer
import com.voicemobile.controller.executor.AiDiagnostics
import com.voicemobile.controller.ui.ConnectedAppsStatus
import com.voicemobile.controller.ui.DiagnosticSeverity
import com.voicemobile.controller.ui.DiagnosticsBuilder
import com.voicemobile.controller.ui.PermissionStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UltimateUpgradeTest {

    private class UltimateFakeGateway : AssistantGateway {
        val executed = mutableListOf<VoiceCommand>()
        val openedChats = mutableListOf<Pair<String, String?>>()
        val searched = mutableListOf<Pair<String?, String>>()
        val composedSmsList = mutableListOf<Triple<String, String, String?>>()
        val composedEmailList = mutableListOf<Triple<String, String?, String?>>()
        var failSearch = false
        var accessibilityEnabled = true
        var lastWeatherCity: String? = null

        private val contacts = listOf(
            ContactEntry("Suraj Bhai", "+919876543210"),
            ContactEntry("Papa", "+919811112222"),
            ContactEntry("Amit Kumar", "+919855556666")
        )

        override fun hasContactsPermission(): Boolean = true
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
        override suspend fun fetchWeather(cityQuery: String?, lang: LanguageStyle): ActionResult {
            lastWeatherCity = cityQuery
            return ActionResult(true, "Weather in ${cityQuery ?: "local"}: 27°C", "27 degrees", lang, true)
        }
        override fun getCurrentTime(lang: LanguageStyle): ActionResult = ActionResult(true, "3:45 PM")
        override fun getBatteryStatus(lang: LanguageStyle): ActionResult = ActionResult(true, "Battery 90%")
        override fun openContacts(lang: LanguageStyle): ActionResult = ActionResult(true, "Opened Contacts")
        override fun closeApp(appQuery: String?, lang: LanguageStyle): ActionResult = ActionResult(true, "Closed")
        override suspend fun searchInApp(appQuery: String?, query: String, lang: LanguageStyle): ActionResult {
            if (failSearch) return ActionResult(false, "Search box unavailable")
            searched.add(appQuery to query)
            return ActionResult(true, "Searched $query in ${appQuery ?: "screen"}")
        }
        override fun readCurrentScreen(lang: LanguageStyle): ActionResult {
            return if (accessibilityEnabled) {
                ActionResult(true, "Currently open app: YouTube. Visible buttons: Search, Shorts.", "YouTube open", lang, true)
            } else {
                super.readCurrentScreen(lang)
            }
        }
        override fun getDeviceInfo(lang: LanguageStyle): ActionResult =
            ActionResult(true, "Pixel • Android 15 • RAM 4.0/8.0 GB", "Device Pixel", lang, true)
        override fun composeSms(phoneNumber: String, contactName: String, message: String?, lang: LanguageStyle): ActionResult {
            composedSmsList.add(Triple(phoneNumber, contactName, message))
            return super.composeSms(phoneNumber, contactName, message, lang)
        }
        override fun composeEmail(recipient: String, subject: String?, body: String?, lang: LanguageStyle): ActionResult {
            composedEmailList.add(Triple(recipient, subject, body))
            return super.composeEmail(recipient, subject, body, lang)
        }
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
    fun `handles three-step task plan with comma and volume percent and reports failures honestly`() = runTest {
        val gateway = UltimateFakeGateway()
        val manager = ConversationManager(gateway)

        // All 3 succeed, Search inherits YouTube from Step 1
        val okRes = manager.handleUtterance("JARVIS, YouTube kholo, music search karo aur volume 30 percent kar do.")
        assertTrue(okRes.success)
        assertTrue(gateway.executed.any { it is VoiceCommand.OpenApp && it.appQuery.equals("YouTube", ignoreCase = true) })
        assertTrue(gateway.searched.any { it.first.equals("YouTube", ignoreCase = true) && it.second == "music" })
        assertTrue(gateway.executed.contains(VoiceCommand.Volume(VolumeAction.SET, 30)))
        assertTrue(okRes.message.contains("Completed (3)"))

        // Partial failure reports both Completed and Incomplete explicitly without hiding failure
        gateway.failSearch = true
        val partialRes = manager.handleUtterance("JARVIS, YouTube kholo, music search karo aur volume 30 percent kar do.")
        assertFalse(partialRes.success)
        assertTrue(partialRes.message.contains("Completed (2)"))
        assertTrue(partialRes.message.contains("Incomplete (1)"))
    }

    @Test
    fun `understands Papa ko bolo, pronoun usko bolo, and WhatsApp kholo aur Amit ka chat kholo`() = runTest {
        val gateway = UltimateFakeGateway()
        val manager = ConversationManager(gateway)

        // Step 1: Open WhatsApp + open Amit's chat cleanly
        val chatRes = manager.handleUtterance("WhatsApp kholo aur Amit ka chat kholo")
        assertTrue(chatRes.success)
        assertEquals(1, gateway.openedChats.size)
        assertEquals("+919855556666", gateway.openedChats.first().first)

        // Step 2: Pronoun "usko bolo main baad mein baat karunga" uses lastContactName ("Amit Kumar")
        val pronounRes = manager.handleUtterance("Usko bolo main baad mein baat karunga")
        assertTrue(pronounRes.success)
        assertTrue(manager.state.value is ConversationState.AwaitingSendConfirmation)
        val confirmState = manager.state.value as ConversationState.AwaitingSendConfirmation
        assertEquals("Amit Kumar", confirmState.contactName)
        assertEquals("main baad mein baat karunga", confirmState.messageText)

        // Cancel cleanly and verify "Papa ko bolo main ghar aa raha hoon"
        manager.handleUtterance("Cancel")
        val papaRes = manager.handleUtterance("Papa ko bolo main ghar aa raha hoon")
        assertTrue(papaRes.success)
        val papaState = manager.state.value as ConversationState.AwaitingSendConfirmation
        assertEquals("Papa", papaState.contactName)
        assertEquals("main ghar aa raha hoon", papaState.messageText)
    }

    @Test
    fun `supports SMS, Email, Screen Understanding, Device Info, Battery Saver, and Mobile Data`() = runTest {
        val gateway = UltimateFakeGateway()
        val manager = ConversationManager(gateway)

        val smsRes = manager.handleUtterance("Suraj ko SMS bhejo hello bhai")
        assertTrue(smsRes.success)
        assertEquals("Suraj Bhai", gateway.composedSmsList.first().second)
        assertEquals("hello bhai", gateway.composedSmsList.first().third)

        val emailRes = manager.handleUtterance("Amit ko email likho meeting at 5 PM")
        assertTrue(emailRes.success)
        assertEquals(1, gateway.composedEmailList.size)

        val screenRes = manager.handleUtterance("Screen par kya hai?")
        assertTrue(screenRes.success)
        assertTrue(screenRes.message.contains("YouTube"))

        val infoRes = manager.handleUtterance("Device info batao")
        assertTrue(infoRes.success)
        assertTrue(infoRes.message.contains("Android"))

        assertEquals(
            VoiceCommand.OpenSettings(SettingsSection.BATTERY_SAVER),
            SemanticIntentAnalyzer.analyze("Open battery saver settings").command
        )
        assertEquals(
            VoiceCommand.OpenSettings(SettingsSection.MOBILE_DATA),
            SemanticIntentAnalyzer.analyze("Open mobile data settings").command
        )
    }

    @Test
    fun `manages tasks with repeating reminders, repeat last response, stop speaking, and default city`() = runTest {
        val gateway = UltimateFakeGateway()
        val taskStore = InMemoryTaskStore()
        val manager = ConversationManager(
            gateway = gateway,
            taskStore = taskStore,
            defaultCityProvider = { "Mumbai" }
        )

        val addTask = manager.handleUtterance("Daily exercise ka repeating reminder lagao")
        assertTrue(addTask.success)
        assertEquals(1, taskStore.getTasks().size)
        assertEquals(TaskRepeatRule.DAILY, taskStore.getTasks().first().repeatRule)

        val listTasks = manager.handleUtterance("Task list dikhao")
        assertTrue(listTasks.success)
        assertTrue(listTasks.spokenFeedback.contains("exercise", ignoreCase = true))

        val weather = manager.handleUtterance("Mujhe weather batao")
        assertTrue(weather.success)
        assertEquals("Mumbai", gateway.lastWeatherCity)

        // Repeat last response
        val repeated = manager.handleUtterance("Dobara bolo")
        assertTrue(repeated.success)
        assertEquals(weather.spokenFeedback, repeated.spokenFeedback)

        // Stop speaking intent parses accurately
        assertEquals(VoiceCommand.StopSpeaking, SemanticIntentAnalyzer.analyze("Chup raho").command)
    }

    @Test
    fun `self-diagnostic builder accurately detects missing permissions vs healthy state`() {
        val brokenSnap = DiagnosticsBuilder.build(
            permissions = PermissionStatus(hasMicPermission = false, isAccessibilityConnected = false),
            connectedApps = ConnectedAppsStatus(internetConnected = false),
            settings = UserSettings(aiBrainEnabled = true, aiApiKey = "", themeMode = AppThemeMode.DARK_SCI_FI),
            aiDiagnostics = AiDiagnostics(totalRequests = 2, rateLimitHits = 1, lastErrorMessage = "HTTP 429"),
            isForegroundServiceRunning = false,
            failedCommandCount = 1
        )
        assertTrue(brokenSnap.issueCount >= 4)
        assertFalse(brokenSnap.onlineModeAvailable)
        assertTrue(brokenSnap.items.any { it.id == "mic" && it.severity == DiagnosticSeverity.CRITICAL })

        val healthySnap = DiagnosticsBuilder.build(
            permissions = PermissionStatus(
                hasMicPermission = true,
                isAccessibilityConnected = true,
                isNotificationAccessEnabled = true,
                hasWriteSettingsPermission = true,
                isBatteryOptimizationIgnored = true,
                hasContactsPermission = true,
                hasCallPhonePermission = true
            ),
            connectedApps = ConnectedAppsStatus(internetConnected = true),
            settings = UserSettings(aiBrainEnabled = false),
            aiDiagnostics = AiDiagnostics(),
            isForegroundServiceRunning = false,
            failedCommandCount = 0
        )
        assertEquals(0, healthySnap.issueCount)
        assertTrue(healthySnap.onlineModeAvailable)
    }
}
