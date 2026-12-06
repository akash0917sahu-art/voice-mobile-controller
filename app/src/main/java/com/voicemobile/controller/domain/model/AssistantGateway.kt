package com.voicemobile.controller.domain.model

import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.domain.parser.ContactEntry

/**
 * Abstraction over real Android device actions so [ConversationManager] can be
 * thoroughly unit-tested while executing real system actions at runtime.
 */
interface AssistantGateway {
    fun hasContactsPermission(): Boolean
    fun findContact(query: String): ContactEntry?
    fun isWhatsAppInstalled(): Boolean
    fun openWhatsAppChat(phoneNumber: String, draftText: String?): ActionResult
    suspend fun prepareWhatsAppDraft(draftText: String): Boolean
    suspend fun sendWhatsAppAndVerify(expectedDraft: String): Boolean
    fun placeCall(phoneNumber: String, contactName: String, lang: LanguageStyle): ActionResult
    suspend fun fetchWeather(cityQuery: String?, lang: LanguageStyle): ActionResult
    fun getCurrentTime(lang: LanguageStyle): ActionResult
    suspend fun executeDeviceCommand(
        command: VoiceCommand,
        lang: LanguageStyle,
        privilegedMode: PrivilegedBridgeMode
    ): ActionResult
}
