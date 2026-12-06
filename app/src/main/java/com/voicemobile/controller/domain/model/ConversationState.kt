package com.voicemobile.controller.domain.model

import com.voicemobile.controller.domain.parser.ContactEntry

enum class PendingActionKind {
    WHATSAPP_MESSAGE,
    PHONE_CALL
}

sealed interface ConversationState {
    data object Idle : ConversationState

    data class AwaitingRecipient(
        val actionKind: PendingActionKind,
        val pendingMessage: String?,
        val language: LanguageStyle,
        val chatOnly: Boolean = false
    ) : ConversationState

    data class AwaitingContactChoice(
        val actionKind: PendingActionKind,
        val options: List<ContactEntry>,
        val pendingMessage: String?,
        val language: LanguageStyle
    ) : ConversationState

    data class AwaitingMessageBody(
        val contactName: String,
        val phoneNumber: String,
        val chatOpened: Boolean,
        val language: LanguageStyle
    ) : ConversationState

    data class AwaitingSendConfirmation(
        val contactName: String,
        val phoneNumber: String,
        val messageText: String,
        val chatOpened: Boolean,
        val language: LanguageStyle
    ) : ConversationState

    data class AwaitingCallConfirmation(
        val contactName: String,
        val phoneNumber: String,
        val language: LanguageStyle
    ) : ConversationState

    data class AwaitingSearchQuery(
        val appQuery: String?,
        val language: LanguageStyle
    ) : ConversationState
}
