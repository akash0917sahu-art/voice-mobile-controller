package com.voicemobile.controller.domain.model

data class ActionResult(
    val success: Boolean,
    val message: String,
    val spokenFeedback: String = message
)
