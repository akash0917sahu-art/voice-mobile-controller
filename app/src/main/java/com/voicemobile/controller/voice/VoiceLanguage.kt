package com.voicemobile.controller.voice

import java.util.Locale

enum class VoiceLanguage(
    val displayName: String,
    val shortLabel: String,
    val speechTag: String,
    val ttsLocale: Locale
) {
    HINGLISH_AUTO(
        displayName = "Hinglish / Auto (en-IN)",
        shortLabel = "Hinglish",
        speechTag = "en-IN",
        ttsLocale = Locale("en", "IN")
    ),
    HINDI(
        displayName = "Hindi (hi-IN)",
        shortLabel = "हिन्दी",
        speechTag = "hi-IN",
        ttsLocale = Locale("hi", "IN")
    ),
    ENGLISH_IN(
        displayName = "English (India)",
        shortLabel = "EN-IN",
        speechTag = "en-IN",
        ttsLocale = Locale("en", "IN")
    ),
    ENGLISH_US(
        displayName = "English (US)",
        shortLabel = "EN-US",
        speechTag = "en-US",
        ttsLocale = Locale.US
    )
}
