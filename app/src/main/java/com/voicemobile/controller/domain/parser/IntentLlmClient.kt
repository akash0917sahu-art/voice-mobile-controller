package com.voicemobile.controller.domain.parser

import com.voicemobile.controller.domain.model.ConversationState

interface IntentLlmClient {
    fun isConfigured(): Boolean
    suspend fun classify(
        transcript: String,
        conversationState: ConversationState,
        lastContactName: String?
    ): SemanticParseResult?
}
