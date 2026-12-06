package com.voicemobile.controller.domain.parser

import java.util.Locale
import kotlin.math.min

data class ContactEntry(
    val displayName: String,
    val phoneNumber: String,
    val nickname: String? = null
)

/**
 * Pure Kotlin contact name matcher supporting Hindi/English relation words
 * (papa/dad, mummy/mom, brother/bhai) and honorific stripping.
 */
object ContactMatcher {

    private val honorificSuffixes = setOf(
        "bhai", "bhaiya", "bhaiyaa", "ji", "sir", "di", "didi", "bro",
        "dost", "friend", "mitr", "yaar", "uncle", "aunty",
        "भाई", "भैया", "जी", "सर", "दीदी", "दोस्त", "यार"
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
        "didi" to listOf("didi", "sister", "di", "behen", "दीदी", "बहन"),
        "बहन" to listOf("बहन", "behen", "sister", "didi", "दीदी"),
        "maa" to listOf("maa", "mummy", "mom", "mother", "माँ", "मम्मी"),
        "माँ" to listOf("माँ", "maa", "mummy", "mom", "mother"),
        "friend" to listOf("friend", "dost", "yaar", "दोस्त", "यार"),
        "दोस्त" to listOf("दोस्त", "dost", "friend", "yaar"),
        "chacha" to listOf("chacha", "uncle", "चाचा"),
        "चाचा" to listOf("चाचा", "chacha", "uncle")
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
        return findAllMatches(rawQuery, contacts).firstOrNull()
    }

    fun findAllMatches(rawQuery: String, contacts: List<ContactEntry>): List<ContactEntry> {
        if (contacts.isEmpty()) return emptyList()
        val candidates = expandQueries(rawQuery)
        if (candidates.isEmpty()) return emptyList()

        val scored = linkedMapOf<ContactEntry, Int>()
        fun addMatch(entry: ContactEntry, score: Int) {
            val prev = scored[entry] ?: 0
            if (score > prev) scored[entry] = score
        }

        // 1. Exact display name or nickname match
        for (q in candidates) {
            contacts.filter {
                normalize(it.displayName) == q ||
                    (!it.nickname.isNullOrBlank() && normalize(it.nickname) == q)
            }.forEach { addMatch(it, 100) }
        }

        // 2. Starts with match (name or nickname)
        for (q in candidates) {
            contacts.filter {
                normalize(it.displayName).startsWith(q) ||
                    (!it.nickname.isNullOrBlank() && normalize(it.nickname).startsWith(q))
            }.forEach { addMatch(it, 85) }
        }

        // 3. Word-level or substring contains (name or nickname)
        for (q in candidates) {
            contacts.filter {
                val nameNorm = normalize(it.displayName)
                val nickNorm = it.nickname?.let(::normalize).orEmpty()
                nameNorm.split(' ').any { token -> token == q } ||
                    nameNorm.contains(q) ||
                    (nickNorm.isNotEmpty() && (nickNorm.split(' ').any { token -> token == q } || nickNorm.contains(q)))
            }.forEach { addMatch(it, 70) }
        }

        if (scored.isNotEmpty()) {
            return scored.entries
                .sortedByDescending { it.value }
                .map { it.key }
        }

        // 4. Fuzzy match for minor STT spelling variants (e.g. "Sooraj" vs "Suraj")
        val fuzzyMatches = mutableListOf<Pair<ContactEntry, Double>>()
        for (q in candidates) {
            if (q.length < 3) continue
            for (c in contacts) {
                val tokens = normalize(c.displayName).split(' ').filter { it.isNotEmpty() }
                var bestRatio = Double.MAX_VALUE
                for (token in tokens + listOf(normalize(c.displayName))) {
                    if (token.isEmpty()) continue
                    val dist = levenshtein(q, token)
                    val ratio = dist.toDouble() / maxOf(q.length, token.length).toDouble()
                    if (ratio <= 0.34 && ratio < bestRatio) {
                        bestRatio = ratio
                    }
                }
                if (bestRatio <= 0.34) {
                    fuzzyMatches.add(c to bestRatio)
                }
            }
        }
        return fuzzyMatches
            .sortedBy { it.second }
            .map { it.first }
            .distinct()
    }

    private fun expandQueries(rawQuery: String): List<String> {
        val norm = normalize(rawQuery)
        if (norm.isEmpty()) return emptyList()

        val result = linkedSetOf(norm)

        // Add transliterated words if Devanagari tokens match known hints or phonetic transliteration
        val words = norm.split(' ').filter { it.isNotEmpty() }
        val transliteratedWords = words.map {
            hindiToLatinNameHints[it] ?: DevanagariTransliterator.transliterate(it)
        }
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
