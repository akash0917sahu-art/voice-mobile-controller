package com.voicemobile.controller.domain.model

import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.domain.parser.ContactEntry

/**
 * Abstraction over real Android device actions so [ConversationManager]
 * can be unit-tested thoroughly while executing real Android system actions at runtime.
 */
interface AssistantGateway {
    fun hasContactsPermission(): Boolean
    fun hasCallPermission(): Boolean = true
    fun isAccessibilityEnabled(): Boolean = true
    suspend fun findContact(query: String): ContactEntry?
    suspend fun findMatchingContacts(query: String): List<ContactEntry>
    fun isWhatsAppInstalled(): Boolean
    fun openWhatsAppChat(phoneNumber: String, draftText: String?): ActionResult
    suspend fun prepareWhatsAppDraft(draftText: String): Boolean
    suspend fun sendWhatsAppAndVerify(expectedDraft: String): Boolean
    fun placeCall(phoneNumber: String, contactName: String, lang: LanguageStyle): ActionResult
    suspend fun fetchWeather(cityQuery: String?, lang: LanguageStyle): ActionResult
    fun getCurrentTime(lang: LanguageStyle): ActionResult
    fun getBatteryStatus(lang: LanguageStyle): ActionResult
    fun openContacts(lang: LanguageStyle): ActionResult
    fun closeApp(appQuery: String?, lang: LanguageStyle): ActionResult
    suspend fun searchInApp(appQuery: String?, query: String, lang: LanguageStyle): ActionResult
    suspend fun executeDeviceCommand(
        command: VoiceCommand,
        lang: LanguageStyle,
        privilegedMode: PrivilegedBridgeMode
    ): ActionResult

    fun readNotifications(filterApp: String?, lang: LanguageStyle): ActionResult {
        val msg = when (lang) {
            LanguageStyle.HINDI -> "नोटिफिकेशन पढ़ने के लिए Notification Access अनुमति आवश्यक है।"
            LanguageStyle.HINGLISH -> "Notifications पढ़ने के लिए Notification Access permission ज़रूरी है।"
            LanguageStyle.ENGLISH -> "Notification Access permission is required to read notifications."
        }
        return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
    }

    fun readCurrentScreen(lang: LanguageStyle): ActionResult {
        val msg = when (lang) {
            LanguageStyle.HINDI -> "स्क्रीन की जानकारी पढ़ने के लिए Accessibility Service चालू करें।"
            LanguageStyle.HINGLISH -> "Screen पढ़ने के लिए Accessibility Service ऑन करें सर।"
            LanguageStyle.ENGLISH -> "Enable Accessibility Service so I can read visible screen elements, sir."
        }
        return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
    }

    fun getDeviceInfo(lang: LanguageStyle): ActionResult {
        val msg = "Device info query handled."
        return ActionResult(true, msg, msg, lang, verifiedCompletion = true)
    }

    fun composeSms(phoneNumber: String, contactName: String, message: String?, lang: LanguageStyle): ActionResult {
        val msg = when (lang) {
            LanguageStyle.HINDI -> "जी सर, $contactName के लिए SMS ड्राफ्ट तैयार कर दिया है।"
            LanguageStyle.HINGLISH -> "जी सर, $contactName के लिए SMS draft तैयार कर दिया है।"
            LanguageStyle.ENGLISH -> "Prepared SMS draft for $contactName, sir."
        }
        return ActionResult(true, msg, msg, lang, verifiedCompletion = true)
    }

    fun composeEmail(recipient: String, subject: String?, body: String?, lang: LanguageStyle): ActionResult {
        val msg = when (lang) {
            LanguageStyle.HINDI -> "जी सर, ईमेल ड्राफ्ट खोल रहा हूँ।"
            LanguageStyle.HINGLISH -> "जी सर, email draft खोल रहा हूँ।"
            LanguageStyle.ENGLISH -> "Opening email draft, sir."
        }
        return ActionResult(true, msg, msg, lang, verifiedCompletion = true)
    }
}
