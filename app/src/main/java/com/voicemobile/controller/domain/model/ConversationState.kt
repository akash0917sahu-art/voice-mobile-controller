package com.voicemobile.controller.domain.model

sealed interface ConversationState {
    data object Idle : ConversationState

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
}
