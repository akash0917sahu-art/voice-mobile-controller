package com.voicemobile.controller.domain.model

data class ActionResult(
    val success: Boolean,
    val message: String,
    val spokenFeedback: String = message,
    val detectedLanguage: LanguageStyle = LanguageStyle.ENGLISH,
    val verifiedCompletion: Boolean = success,
    val ignored: Boolean = false
)
