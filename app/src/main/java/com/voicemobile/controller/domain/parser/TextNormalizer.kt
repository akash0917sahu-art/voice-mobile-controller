package com.voicemobile.controller.domain.parser

import java.util.Locale

/**
 * Normalizes noisy STT output, strips wake prefixes, and corrects common
 * phonetic/pronunciation typos in Hindi/Hinglish/English speech transcripts.
 */
object TextNormalizer {

    private val wakePrefixRegex = Regex(
        pattern = """^(?:hey\s+|hi\s+|ok\s+|okay\s+|hello\s+)?jarvis[\s,:-]*""",
        option = RegexOption.IGNORE_CASE
    )
    private val wakeHindiPrefixRegex = Regex("""^(?:हे\s+|ओके\s+)?जार्विस[\s,:-]*""")

    private val phoneticReplacements: List<Pair<Regex, String>> = listOf(
        Regex("""\b(wattsapp|watsapp|whatsup|what's\s*up|whtsapp|whastapp|whatsap)\b""", RegexOption.IGNORE_CASE) to "whatsapp",
        Regex("""\b(utube|yutube|youtbe|you\s+tube)\b""", RegexOption.IGNORE_CASE) to "youtube",
        Regex("""\b(instgram|instagrm)\b""", RegexOption.IGNORE_CASE) to "instagram",
        Regex("""\b(tarch|torche)\b""", RegexOption.IGNORE_CASE) to "torch",
        Regex("""\b(flaslight|flash\s+lite|fleshlight)\b""", RegexOption.IGNORE_CASE) to "flashlight",
        Regex("""\b(scrol|skrol|skroll)\b""", RegexOption.IGNORE_CASE) to "scroll",
        Regex("""\b(volum|vollume|valume)\b""", RegexOption.IGNORE_CASE) to "volume",
        Regex("""\b(skreenshot|screenshort|screen\s+short)\b""", RegexOption.IGNORE_CASE) to "screenshot",
        Regex("""\b(messaage|messege|massege|massages|masg)\b""", RegexOption.IGNORE_CASE) to "message",
        Regex("""\b(battry|batery|battary|bettery)\b""", RegexOption.IGNORE_CASE) to "battery",
        Regex("""\b(wether|wheather|waether)\b""", RegexOption.IGNORE_CASE) to "weather",
        Regex("""\b(contect|contects|contakt)\b""", RegexOption.IGNORE_CASE) to "contacts",
        Regex("""\b(blutooth|bluetoth)\b""", RegexOption.IGNORE_CASE) to "bluetooth",
        Regex("""\b(setings|seting|settngs)\b""", RegexOption.IGNORE_CASE) to "settings",
        Regex("""\b(khlolo|kholoo)\b""", RegexOption.IGNORE_CASE) to "kholo"
    )

    fun stripWakeWord(raw: String): String {
        return raw.trim()
            .replace(wakePrefixRegex, "")
            .replace(wakeHindiPrefixRegex, "")
            .trim()
    }

    fun correctPhonetics(raw: String): String {
        var result = raw
        for ((pattern, replacement) in phoneticReplacements) {
            result = result.replace(pattern, replacement)
        }
        return result
    }

    fun normalizeForNlu(raw: String): String {
        val stripped = stripWakeWord(raw)
        val corrected = correctPhonetics(stripped)
        return corrected
            .lowercase(Locale.ROOT)
            .replace(Regex("""[,।?!.]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
