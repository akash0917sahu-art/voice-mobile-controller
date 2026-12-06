package com.voicemobile.controller.domain.parser

import java.util.Locale
import kotlin.math.min

data class ContactEntry(
    val displayName: String,
    val phoneNumber: String
)

/**
 * Pure Kotlin contact name matcher supporting Hindi/English relation words
 * (papa/dad, mummy/mom, brother/bhai) and honorific stripping.
 */
object ContactMatcher {

    private val honorificSuffixes = setOf(
        "bhai", "bhaiya", "bhaiyaa", "ji", "sir", "di", "didi", "bro",
        "भाई", "भैया", "जी", "सर", "दीदी"
    )

    private val relationAliases: Map<String, List<String>> = mapOf(
        "papa" to listOf("papa", "dad", "father", "pita", "pitaji", "पापा", "डैड", "पिताजी"),
        "dad" to listOf("dad", "papa", "father", "पापा"),
        "father" to listOf("father", "dad", "papa", "पापा"),
        "पापा" to listOf("पापा", "papa", "dad", "father"),
        "mummy" to listOf("mummy", "mom", "mother", "maa", "mata", "मम्मी", "माँ", "मदर"),
        "mom" to listOf("mom", "mummy", "mother", "maa", "मम्मी"),
        "mother" to listOf("mother", "mom", "mummy", "maa", "मम्मी"),
        "मम्मी" to listOf("मम्मी", "mummy", "mom", "mother", "maa"),
        "brother" to listOf("brother", "bhai", "bhaiya", "bro", "भाई", "भैया"),
        "bhai" to listOf("bhai", "brother", "bhaiya", "bro", "भाई"),
        "भाई" to listOf("भाई", "bhai", "brother", "bhaiya"),
        "sister" to listOf("sister", "didi", "behen", "di", "दीदी", "बहन"),
        "didi" to listOf("didi", "sister", "di", "दीदी")
    )

    private val hindiToLatinNameHints: Map<String, String> = mapOf(
        "सूरज" to "suraj",
        "राहुल" to "rahul",
        "अमित" to "amit",
        "रोहित" to "rohit",
        "विकास" to "vikas",
        "अजय" to "ajay",
        "विजय" to "vijay",
        "आकाश" to "akash",
        "पापा" to "papa",
        "मम्मी" to "mummy",
        "भाई" to "bhai",
        "दीदी" to "didi"
    )

    fun findBestMatch(rawQuery: String, contacts: List<ContactEntry>): ContactEntry? {
        if (contacts.isEmpty()) return null
        val candidates = expandQueries(rawQuery)
        if (candidates.isEmpty()) return null

        // 1. Exact display name match
        for (q in candidates) {
            contacts.firstOrNull { normalize(it.displayName) == q }?.let { return it }
        }

        // 2. Starts with match
        for (q in candidates) {
            contacts.firstOrNull { normalize(it.displayName).startsWith(q) }?.let { return it }
        }

        // 3. Word-level or substring contains
        for (q in candidates) {
            contacts.firstOrNull {
                val nameNorm = normalize(it.displayName)
                nameNorm.split(' ').any { token -> token == q } || nameNorm.contains(q)
            }?.let { return it }
        }

        // 4. Fuzzy match for minor STT spelling variants (e.g. "Sooraj" vs "Suraj")
        var best: ContactEntry? = null
        var bestScore = Double.MAX_VALUE
        for (q in candidates) {
            if (q.length < 3) continue
            for (c in contacts) {
                val tokens = normalize(c.displayName).split(' ').filter { it.isNotEmpty() }
                for (token in tokens + listOf(normalize(c.displayName))) {
                    if (token.isEmpty()) continue
                    val dist = levenshtein(q, token)
                    val ratio = dist.toDouble() / maxOf(q.length, token.length).toDouble()
                    if (ratio <= 0.34 && ratio < bestScore) {
                        bestScore = ratio
                        best = c
                    }
                }
            }
        }
        return best
    }

    private fun expandQueries(rawQuery: String): List<String> {
        val norm = normalize(rawQuery)
        if (norm.isEmpty()) return emptyList()

        val result = linkedSetOf(norm)

        // Add transliterated words if Devanagari tokens match known common names/relations
        val words = norm.split(' ').filter { it.isNotEmpty() }
        val transliteratedWords = words.map { hindiToLatinNameHints[it] ?: it }
        val transliterated = transliteratedWords.joinToString(" ")
        if (transliterated != norm) {
            result.add(transliterated)
        }

        // Strip trailing honorifics like "bhai", "ji", "sir" as fallback candidates
        val strippedOriginal = words.filterNot { it in honorificSuffixes }.joinToString(" ")
        if (strippedOriginal.isNotEmpty()) {
            result.add(strippedOriginal)
        }
        val strippedTranslit = transliteratedWords.filterNot { it in honorificSuffixes }.joinToString(" ")
        if (strippedTranslit.isNotEmpty()) {
            result.add(strippedTranslit)
        }

        // Expand relation aliases (e.g. "brother" -> "bhai", "papa" -> "dad")
        for (candidate in result.toList()) {
            relationAliases[candidate]?.let { result.addAll(it) }
        }

        return result.toList()
    }

    private fun normalize(input: String): String {
        return input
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
