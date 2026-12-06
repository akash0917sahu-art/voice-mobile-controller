package com.voicemobile.controller.domain.model

data class ExtractedEntities(
    val intentName: String,
    val action: String,
    val application: String? = null,
    val contactName: String? = null,
    val messageContent: String? = null,
    val phoneNumber: String? = null,
    val searchQuery: String? = null,
    val parameters: Map<String, String> = emptyMap(),
    val previousContext: String = "Idle",
    val missingFields: List<String> = emptyList(),
    val source: String = "Local Semantic NLU"
)

data class PipelineTrace(
    val executionId: String = "",
    val rawTranscript: String,
    val normalizedTranscript: String,
    val detectedLanguage: LanguageStyle,
    val entities: ExtractedEntities,
    val stagesCompleted: List<String>,
    val result: ActionResult
)
