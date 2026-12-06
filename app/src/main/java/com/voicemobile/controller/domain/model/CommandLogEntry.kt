package com.voicemobile.controller.domain.model

data class CommandLogEntry(
    val id: Long,
    val timestampMillis: Long,
    val rawTranscript: String,
    val parsedSummary: String,
    val success: Boolean,
    val resultMessage: String,
    val verified: Boolean = success
)
