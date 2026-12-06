package com.voicemobile.controller.domain.parser

import com.voicemobile.controller.domain.model.LanguageStyle
import java.util.Locale

/**
 * Automatically classifies user utterances as [LanguageStyle.HINDI],
 * [LanguageStyle.ENGLISH], or [LanguageStyle.HINGLISH] so JARVIS can
 * respond in the matching language without manual switching.
 */
object LanguageDetector {

    private val devanagariRegex = Regex("""[\u0900-\u097F]""")
    private val latinWordRegex = Regex("""[A-Za-z]{2,}""")

    private val romanHindiMarkers: Set<String> = setOf(
        "kholo", "bhejo", "bhej", "karo", "lagao", "batao", "dikhao", "likho", "dabao",
        "jao", "aao", "chalu", "chalao", "band", "badhao", "badha", "kam", "ghatao",
        "jalao", "bujhao", "mujhe", "mera", "meri", "mere", "tum", "aap", "main", "hum",
        "mein", "hun", "hoon", "hai", "hain", "ho", "haan", "ha", "ji", "nahi", "nahin",
        "mat", "kya", "kaise", "kab", "kahan", "abhi", "aaj", "kal", "ghar", "bhai",
        "bhaiya", "papa", "mummy", "didi", "behen", "dost", "yaar", "sir",
        "ko", "ka", "ke", "ki", "se", "par", "pe", "tak", "aur", "ya",
        "samay", "waqt", "mausam", "kitne", "baje", "awaz", "aawaz", "awaaz",
        "dheemi", "dhimi", "tez", "jyada", "zyada", "wapas", "vapas", "piche", "peeche",
        "upar", "niche", "neeche", "baaye", "baye", "daaye", "daye",
        "lo", "le", "lelo", "do", "de", "dedo", "ruk", "ruko", "chup", "raho",
        "madad", "krpya", "kripaya", "zara", "jara", "batti", "khicho", "bhejna", "karein"
    )

    private val commonEnglishWords: Set<String> = setOf(
        "open", "launch", "start", "close", "send", "message", "call", "dial", "phone",
        "weather", "time", "what", "whats", "what's", "tell", "me", "my", "the", "a", "an",
        "to", "saying", "that", "am", "is", "are", "coming", "home", "go", "back", "scroll",
        "up", "down", "left", "right", "tap", "click", "press", "type", "write", "volume",
        "mute", "unmute", "torch", "flashlight", "on", "off", "settings", "wifi", "bluetooth",
        "screenshot", "lock", "screen", "yes", "no", "cancel", "stop", "help", "please",
        "brother", "sister", "father", "mother", "dad", "mom", "today", "now", "in", "minutes"
    )

    fun detect(input: String, fallback: LanguageStyle = LanguageStyle.HINGLISH): LanguageStyle {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return fallback

        val hasDevanagari = devanagariRegex.containsMatchIn(trimmed)
        val latinWords = latinWordRegex.findAll(trimmed)
            .map { it.value.lowercase(Locale.ROOT) }
            .toList()

        if (hasDevanagari) {
            return if (latinWords.isEmpty()) {
                LanguageStyle.HINDI
            } else {
                LanguageStyle.HINGLISH
            }
        }

        val tokens = trimmed
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}\s']"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.isNotEmpty() }

        if (tokens.isEmpty()) return fallback

        val hindiMarkerHits = tokens.count { it in romanHindiMarkers }
        val englishWordHits = tokens.count { it in commonEnglishWords }

        return when {
            hindiMarkerHits > 0 && englishWordHits > 0 -> LanguageStyle.HINGLISH
            hindiMarkerHits > 0 -> LanguageStyle.HINGLISH
            else -> LanguageStyle.ENGLISH
        }
    }
}
