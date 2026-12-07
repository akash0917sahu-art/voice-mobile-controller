package com.voicemobile.controller.domain.parser

import java.util.Locale
import kotlin.math.min

data class LaunchableAppInfo(
    val label: String,
    val packageName: String
)

/**
 * Pure Kotlin matcher that resolves spoken app names (English, Hinglish, or Hindi Devanagari)
 * against installed launchable applications.
 */
object AppNameMatcher {

    private val hindiToLatinAliases: Map<String, List<String>> = mapOf(
        "व्हाट्सएप" to listOf("whatsapp"),
        "व्हाट्सऐप" to listOf("whatsapp"),
        "यूट्यूब" to listOf("youtube"),
        "क्रोम" to listOf("chrome", "google chrome"),
        "कैमरा" to listOf("camera"),
        "सेटिंग्स" to listOf("settings"),
        "सेटिंग" to listOf("settings"),
        "मैप्स" to listOf("maps", "google maps"),
        "गूगल मैप्स" to listOf("maps", "google maps"),
        "गूगल मैप" to listOf("maps", "google maps"),
        "जीमेल" to listOf("gmail"),
        "फोन" to listOf("phone", "dialer", "contacts"),
        "डायलर" to listOf("phone", "dialer"),
        "मैसेज" to listOf("messages", "messaging"),
        "मैसेजेस" to listOf("messages", "messaging"),
        "इंस्टाग्राम" to listOf("instagram"),
        "फेसबुक" to listOf("facebook"),
        "टेलीग्राम" to listOf("telegram"),
        "स्पॉटिफाई" to listOf("spotify"),
        "प्ले स्टोर" to listOf("play store", "google play store"),
        "कैलकुलेटर" to listOf("calculator"),
        "घड़ी" to listOf("clock"),
        "क्लॉक" to listOf("clock"),
        "गैलरी" to listOf("gallery", "photos"),
        "फोटो" to listOf("photos", "gallery"),
        "फाइल्स" to listOf("files", "file manager"),
        "गूगल" to listOf("google")
    )

    private val commonSynonyms: Map<String, List<String>> = mapOf(
        "whats app" to listOf("whatsapp"),
        "you tube" to listOf("youtube"),
        "yt" to listOf("youtube"),
        "insta" to listOf("instagram"),
        "fb" to listOf("facebook"),
        "dialer" to listOf("phone"),
        "call" to listOf("phone"),
        "sms" to listOf("messages"),
        "gallery" to listOf("photos", "gallery"),
        "playstore" to listOf("play store", "google play store"),
        "calc" to listOf("calculator"),
        "browser" to listOf("chrome", "browser")
    )

    fun findBestMatch(query: String, apps: List<LaunchableAppInfo>): LaunchableAppInfo? {
        if (apps.isEmpty()) return null
        val candidates = expandQueries(query)
        if (candidates.isEmpty()) return null

        // 1. Exact label match (case-insensitive)
        for (candidate in candidates) {
            apps.firstOrNull { normalize(it.label) == candidate }?.let { return it }
        }

        // 2. Starts with match
        for (candidate in candidates) {
            apps.firstOrNull { normalize(it.label).startsWith(candidate) }?.let { return it }
        }

        // 3. Contains word / substring match
        for (candidate in candidates) {
            apps.firstOrNull {
                val labelNorm = normalize(it.label)
                labelNorm.contains(candidate) || candidate.contains(labelNorm) && labelNorm.length >= 3
            }?.let { return it }
        }

        // 4. Package-name token match (e.g., "dialer" -> com.google.android.dialer)
        for (candidate in candidates) {
            apps.firstOrNull {
                it.packageName.lowercase(Locale.ROOT).contains(candidate.replace(" ", ""))
            }?.let { return it }
        }

        // 5. Fuzzy Levenshtein match for slight speech-to-text typos (e.g. "whatsap")
        var bestApp: LaunchableAppInfo? = null
        var bestScore = Double.MAX_VALUE
        for (candidate in candidates) {
            if (candidate.length < 3) continue
            for (app in apps) {
                val labelNorm = normalize(app.label)
                if (labelNorm.isEmpty()) continue
                val distance = levenshtein(candidate, labelNorm)
                val maxLen = maxOf(candidate.length, labelNorm.length)
                val ratio = distance.toDouble() / maxLen.toDouble()
                if (ratio <= 0.35 && ratio < bestScore) {
                    bestScore = ratio
                    bestApp = app
                }
            }
        }
        return bestApp
    }

    private fun expandQueries(rawQuery: String): List<String> {
        val norm = normalize(rawQuery)
        if (norm.isEmpty()) return emptyList()
        val result = linkedSetOf(norm)
        hindiToLatinAliases[rawQuery.trim().lowercase(Locale.ROOT)]?.let { result.addAll(it) }
        hindiToLatinAliases[norm]?.let { result.addAll(it) }
        commonSynonyms[norm]?.let { result.addAll(it) }
        if (DevanagariTransliterator.containsDevanagari(norm)) {
            val translit = normalize(DevanagariTransliterator.transliterate(norm))
            if (translit.isNotEmpty()) result.add(translit)
        }
        return result.toList()
    }

    private fun normalize(text: String): String {
        return text
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{M}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }
}
