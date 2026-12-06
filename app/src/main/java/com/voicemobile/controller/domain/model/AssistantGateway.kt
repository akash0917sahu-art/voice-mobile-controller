package com.voicemobile.controller.domain.model

import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.domain.parser.ContactEntry

/**
 * Abstraction over real Android device actions so [AiBrainEngine] / [ConversationManager]
 * can be unit-tested thoroughly while executing real Android system actions at runtime.
 */
interface AssistantGateway {
    fun hasContactsPermission(): Boolean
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
}
