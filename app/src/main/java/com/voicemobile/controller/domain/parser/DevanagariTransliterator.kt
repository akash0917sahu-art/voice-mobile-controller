package com.voicemobile.controller.domain.parser

/**
 * Rule-based Devanagari-to-Latin phonetic transliterator so any Hindi contact
 * or app name spoken in Devanagari (not only a hardcoded list) can match
 * Roman/English contact and app labels.
 */
object DevanagariTransliterator {

    private val independentVowels = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee",
        'उ' to "u", 'ऊ' to "oo", 'ऋ' to "ri",
        'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
        'ऑ' to "o", 'ऍ' to "e"
    )

    private val matras = mapOf(
        'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u",
        'ृ' to "ri", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
        'ॉ' to "o", 'ॅ' to "e"
    )

    private val consonants = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        '\u0958' to "q", '\u0959' to "kh", '\u095A' to "gh", '\u095B' to "z",
        '\u095C' to "r", '\u095D' to "rh", '\u095E' to "f"
    )

    private val devanagariRegex = Regex("""[\u0900-\u097F]""")

    fun containsDevanagari(text: String): Boolean = devanagariRegex.containsMatchIn(text)

    fun transliterate(input: String): String {
        if (!containsDevanagari(input)) return input

        // Normalize decomposed nukta combinations into single Unicode codepoints
        val normalized = input
            .replace("\u0915\u093C", "\u0958")
            .replace("\u0916\u093C", "\u0959")
            .replace("\u0917\u093C", "\u095A")
            .replace("\u091C\u093C", "\u095B")
            .replace("\u0921\u093C", "\u095C")
            .replace("\u0922\u093C", "\u095D")
            .replace("\u092B\u093C", "\u095E")
            .replace("क्ष", "ksh")
            .replace("त्र", "tr")
            .replace("ज्ञ", "gy")
            .replace("श्र", "shr")

        val out = StringBuilder()
        var i = 0
        while (i < normalized.length) {
            val ch = normalized[i]
            val next = normalized.getOrNull(i + 1)

            when {
                ch in independentVowels -> {
                    out.append(independentVowels[ch])
                }
                ch in consonants -> {
                    out.append(consonants[ch])
                    when {
                        next == '्' -> {
                            // Halant suppresses inherent 'a'
                            i++
                        }
                        next != null && next in matras -> {
                            out.append(matras[next])
                            i++
                        }
                        next != null && (next == 'ं' || next == 'ँ') -> {
                            out.append("an")
                            i++
                        }
                        else -> {
                            // Add inherent 'a' unless at end of word
                            val isWordEnd = next == null || next.isWhitespace() || !devanagariRegex.matches(next.toString())
                            if (!isWordEnd) {
                                out.append('a')
                            }
                        }
                    }
                }
                ch == 'ं' || ch == 'ँ' -> out.append("n")
                ch == 'ः' -> out.append("h")
                ch == '्' || ch == '़' -> Unit
                ch == '।' || ch == '॥' -> out.append('.')
                ch in matras -> out.append(matras[ch])
                else -> out.append(ch)
            }
            i++
        }
        return out.toString()
    }
}
