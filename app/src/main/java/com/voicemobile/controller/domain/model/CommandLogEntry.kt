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

/**
 * Technical speech/audio/permission error entry stored separately from normal
 * user commands so Command History is never polluted with "[Mic Input Failed / Empty]".
 */
data class VoiceErrorLogEntry(
    val id: Long,
    val timestampMillis: Long,
    val category: String,
    val errorCode: Int,
    val title: String,
    val details: String,
    val suggestion: String
)
