package com.voicemobile.controller.domain.parser

import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.AssistantGateway
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.JarvisResponses
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.VoiceCommand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages multi-turn conversational context, automatic language matching,
 * pre-action announcements, confirmation gates, and honest status reporting.
 */
class ConversationManager(
    private val gateway: AssistantGateway
) {
    private val _state = MutableStateFlow<ConversationState>(ConversationState.Idle)
    val state: StateFlow<ConversationState> = _state.asStateFlow()

    private val _lastDetectedLanguage = MutableStateFlow(LanguageStyle.HINGLISH)
    val lastDetectedLanguage: StateFlow<LanguageStyle> = _lastDetectedLanguage.asStateFlow()

    private var unknownCounter = 0

    fun resetConversation() {
        _state.value = ConversationState.Idle
    }

    suspend fun handleUtterance(
        rawTranscript: String,
        preferredLanguageOverride: LanguageStyle? = null,
        privilegedMode: PrivilegedBridgeMode = PrivilegedBridgeMode.DISABLED,
        onAnnounce: suspend (String, LanguageStyle) -> Unit = { _, _ -> }
    ): ActionResult {
        val trimmed = rawTranscript.trim()
        if (trimmed.isEmpty()) {
            val lang = preferredLanguageOverride ?: _lastDetectedLanguage.value
            return ActionResult(
                success = false,
                message = "No speech detected.",
                spokenFeedback = "",
                detectedLanguage = lang,
                verifiedCompletion = false
            )
        }

        val detectedLang = preferredLanguageOverride
            ?: LanguageDetector.detect(trimmed, fallback = _lastDetectedLanguage.value)
        _lastDetectedLanguage.value = detectedLang

        val command = VoiceCommandParser.parse(trimmed)
        val currentState = _state.value

        // Handle explicit cancel at any time
        if (command is VoiceCommand.CancelAction) {
            _state.value = ConversationState.Idle
            val msg = JarvisResponses.cancelledAction(detectedLang)
            return ActionResult(true, msg, msg, detectedLang, verifiedCompletion = true)
        }

        // If waiting for message body, accept TypeText payload OR raw free-form speech unless
        // user issued an unrelated explicit system command like "back jao" or "stop listening".
        if (currentState is ConversationState.AwaitingMessageBody) {
            if (command is VoiceCommand.StopListening) {
                _state.value = ConversationState.Idle
                return gateway.executeDeviceCommand(command, detectedLang, privilegedMode)
            }
            val shouldTreatAsMessageBody = command is VoiceCommand.TypeText ||
                command is VoiceCommand.Unknown ||
                command is VoiceCommand.ConfirmAction
            if (shouldTreatAsMessageBody && command !is VoiceCommand.ConfirmAction) {
                val bodyText = when (command) {
                    is VoiceCommand.TypeText -> command.text
                    else -> trimmed
                }.trim()

                if (bodyText.isNotEmpty()) {
                    val preparedInApp = gateway.prepareWhatsAppDraft(bodyText)
                    if (!preparedInApp && currentState.chatOpened) {
                        // Re-open with text query parameter as fallback draft if Accessibility couldn't type
                        gateway.openWhatsAppChat(currentState.phoneNumber, bodyText)
                    }
                    _state.value = ConversationState.AwaitingSendConfirmation(
                        contactName = currentState.contactName,
                        phoneNumber = currentState.phoneNumber,
                        messageText = bodyText,
                        chatOpened = currentState.chatOpened,
                        language = detectedLang
                    )
                    val confirmPrompt = JarvisResponses.messageReadyConfirm(
                        currentState.contactName,
                        bodyText,
                        detectedLang
                    )
                    return ActionResult(
                        success = true,
                        message = "Draft ready for ${currentState.contactName}: \"$bodyText\"",
                        spokenFeedback = confirmPrompt,
                        detectedLanguage = detectedLang,
                        verifiedCompletion = true
                    )
                }
            }
        }

        // If waiting for send or call confirmation
        if (currentState is ConversationState.AwaitingSendConfirmation &&
            command is VoiceCommand.TypeText
        ) {
            val revisedText = command.text.trim()
            if (revisedText.isNotEmpty()) {
                val preparedInApp = gateway.prepareWhatsAppDraft(revisedText)
                if (!preparedInApp && currentState.chatOpened) {
                    gateway.openWhatsAppChat(currentState.phoneNumber, revisedText)
                }
                _state.value = currentState.copy(
                    messageText = revisedText,
                    language = detectedLang
                )
                val confirmPrompt = JarvisResponses.messageReadyConfirm(
                    currentState.contactName,
                    revisedText,
                    detectedLang
                )
                return ActionResult(
                    success = true,
                    message = "Updated draft for ${currentState.contactName}: \"$revisedText\"",
                    spokenFeedback = confirmPrompt,
                    detectedLanguage = detectedLang,
                    verifiedCompletion = true
                )
            }
        }

        if (currentState is ConversationState.AwaitingSendConfirmation &&
            command is VoiceCommand.ConfirmAction
        ) {
            _state.value = ConversationState.Idle
            val verifiedSent = gateway.sendWhatsAppAndVerify(currentState.messageText)
            return if (verifiedSent) {
                val msg = JarvisResponses.messageSentVerified(currentState.contactName, detectedLang)
                ActionResult(
                    success = true,
                    message = "Verified sent to ${currentState.contactName}: \"${currentState.messageText}\"",
                    spokenFeedback = msg,
                    detectedLanguage = detectedLang,
                    verifiedCompletion = true
                )
            } else {
                val msg = JarvisResponses.messagePreparedOnly(currentState.contactName, detectedLang)
                ActionResult(
                    success = false,
                    message = "Draft ready for ${currentState.contactName}, auto-send not verified. Tap Send in WhatsApp.",
                    spokenFeedback = msg,
                    detectedLanguage = detectedLang,
                    verifiedCompletion = false
                )
            }
        }

        if (currentState is ConversationState.AwaitingCallConfirmation &&
            command is VoiceCommand.ConfirmAction
        ) {
            _state.value = ConversationState.Idle
            val preMsg = JarvisResponses.initiatingCall(currentState.contactName, detectedLang)
            onAnnounce(preMsg, detectedLang)
            return gateway.placeCall(currentState.phoneNumber, currentState.contactName, detectedLang)
        }

        // New primary commands
        return when (command) {
            is VoiceCommand.SendWhatsAppMessage -> handleSendWhatsApp(command, detectedLang, onAnnounce)
            is VoiceCommand.CallContact -> handleCallContact(command, detectedLang)
            is VoiceCommand.GetWeather -> {
                onAnnounce(JarvisResponses.checkingWeather(detectedLang), detectedLang)
                gateway.fetchWeather(command.cityQuery, detectedLang)
            }
            VoiceCommand.GetTime -> gateway.getCurrentTime(detectedLang)
            VoiceCommand.ConfirmAction -> {
                val msg = when (detectedLang) {
                    LanguageStyle.HINDI -> "अभी कोई पेंडिंग पुष्टि नहीं है सर।"
                    LanguageStyle.HINGLISH -> "अभी कोई pending confirmation नहीं है सर।"
                    LanguageStyle.ENGLISH -> "There is no pending action to confirm, sir."
                }
                ActionResult(false, msg, msg, detectedLang, verifiedCompletion = false)
            }
            VoiceCommand.Help -> {
                val msg = JarvisResponses.helpOverview(detectedLang)
                ActionResult(true, msg, msg, detectedLang, verifiedCompletion = true)
            }
            is VoiceCommand.Unknown -> {
                val msg = JarvisResponses.unrecognized(detectedLang, unknownCounter++)
                ActionResult(
                    success = false,
                    message = "Unrecognized: \"$trimmed\"",
                    spokenFeedback = msg,
                    detectedLanguage = detectedLang,
                    verifiedCompletion = false
                )
            }
            else -> {
                if (command is VoiceCommand.StopListening) {
                    _state.value = ConversationState.Idle
                }
                gateway.executeDeviceCommand(command, detectedLang, privilegedMode)
            }
        }
    }

    private suspend fun handleSendWhatsApp(
        command: VoiceCommand.SendWhatsAppMessage,
        lang: LanguageStyle,
        onAnnounce: suspend (String, LanguageStyle) -> Unit
    ): ActionResult {
        if (!gateway.hasContactsPermission()) {
            val msg = JarvisResponses.contactsPermissionNeeded(lang)
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }

        val contact = gateway.findContact(command.contactQuery)
        if (contact == null) {
            val msg = JarvisResponses.contactNotFound(command.contactQuery, lang)
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }

        if (!gateway.isWhatsAppInstalled()) {
            val msg = when (lang) {
                LanguageStyle.HINDI -> "इस डिवाइस पर WhatsApp इंस्टॉल नहीं है सर।"
                LanguageStyle.HINGLISH -> "इस phone में WhatsApp installed नहीं है सर।"
                LanguageStyle.ENGLISH -> "WhatsApp is not installed on this device, sir."
            }
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }

        onAnnounce(JarvisResponses.openingWhatsAppChat(contact.displayName, lang), lang)
        val openResult = gateway.openWhatsAppChat(contact.phoneNumber, command.messageText)
        if (!openResult.success) {
            return openResult.copy(detectedLanguage = lang)
        }

        val initialBody = command.messageText?.trim().orEmpty()
        if (initialBody.isEmpty()) {
            _state.value = ConversationState.AwaitingMessageBody(
                contactName = contact.displayName,
                phoneNumber = contact.phoneNumber,
                chatOpened = true,
                language = lang
            )
            val askBody = JarvisResponses.askMessageBody(contact.displayName, lang)
            return ActionResult(
                success = true,
                message = "Opened WhatsApp chat for ${contact.displayName}. Waiting for message text.",
                spokenFeedback = askBody,
                detectedLanguage = lang,
                verifiedCompletion = true
            )
        } else {
            gateway.prepareWhatsAppDraft(initialBody)
            _state.value = ConversationState.AwaitingSendConfirmation(
                contactName = contact.displayName,
                phoneNumber = contact.phoneNumber,
                messageText = initialBody,
                chatOpened = true,
                language = lang
            )
            val askConfirm = JarvisResponses.messageReadyConfirm(contact.displayName, initialBody, lang)
            return ActionResult(
                success = true,
                message = "Draft ready for ${contact.displayName}: \"$initialBody\"",
                spokenFeedback = askConfirm,
                detectedLanguage = lang,
                verifiedCompletion = true
            )
        }
    }

    private fun handleCallContact(
        command: VoiceCommand.CallContact,
        lang: LanguageStyle
    ): ActionResult {
        if (!gateway.hasContactsPermission()) {
            val msg = JarvisResponses.contactsPermissionNeeded(lang)
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }

        val contact = gateway.findContact(command.contactQuery)
        if (contact == null) {
            val msg = JarvisResponses.contactNotFound(command.contactQuery, lang)
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }

        _state.value = ConversationState.AwaitingCallConfirmation(
            contactName = contact.displayName,
            phoneNumber = contact.phoneNumber,
            language = lang
        )
        val prompt = JarvisResponses.contactFoundConfirmCall(contact.displayName, lang)
        return ActionResult(
            success = true,
            message = "Found ${contact.displayName} (${contact.phoneNumber}). Awaiting call confirmation.",
            spokenFeedback = prompt,
            detectedLanguage = lang,
            verifiedCompletion = true
        )
    }
}
