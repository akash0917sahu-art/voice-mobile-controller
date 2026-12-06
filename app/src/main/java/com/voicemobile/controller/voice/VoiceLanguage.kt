package com.voicemobile.controller.voice

import com.voicemobile.controller.domain.model.LanguageStyle
import java.util.Locale

enum class VoiceLanguage(
    val displayName: String,
    val shortLabel: String,
    val speechTag: String,
    val ttsLocale: Locale,
    val fixedResponseLanguage: LanguageStyle?
) {
    AUTO_DETECT(
        displayName = "Auto-Detect (Hindi / English / Hinglish)",
        shortLabel = "Auto",
        speechTag = "en-IN",
        ttsLocale = Locale("hi", "IN"),
        fixedResponseLanguage = null
    ),
    HINGLISH(
        displayName = "Hinglish (Hindi + English)",
        shortLabel = "Hinglish",
        speechTag = "en-IN",
        ttsLocale = Locale("hi", "IN"),
        fixedResponseLanguage = LanguageStyle.HINGLISH
    ),
    HINDI(
        displayName = "Hindi (hi-IN)",
        shortLabel = "हिन्दी",
        speechTag = "hi-IN",
        ttsLocale = Locale("hi", "IN"),
        fixedResponseLanguage = LanguageStyle.HINDI
    ),
    ENGLISH_IN(
        displayName = "English (India)",
        shortLabel = "EN-IN",
        speechTag = "en-IN",
        ttsLocale = Locale("en", "IN"),
        fixedResponseLanguage = LanguageStyle.ENGLISH
    ),
    ENGLISH_US(
        displayName = "English (US)",
        shortLabel = "EN-US",
        speechTag = "en-US",
        ttsLocale = Locale.US,
        fixedResponseLanguage = LanguageStyle.ENGLISH
    )
}
