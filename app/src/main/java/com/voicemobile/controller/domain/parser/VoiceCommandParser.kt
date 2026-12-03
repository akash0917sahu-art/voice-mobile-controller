package com.voicemobile.controller.domain.parser

import com.voicemobile.controller.domain.model.NavigationTarget
import com.voicemobile.controller.domain.model.ScrollDirection
import com.voicemobile.controller.domain.model.SettingsSection
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.model.VolumeAction
import java.util.Locale

/**
 * Pure Kotlin parser that maps English, Hindi (Devanagari), and Hinglish voice
 * transcripts into structured [VoiceCommand] intents.
 */
object VoiceCommandParser {

    private val politeWordsRegex = Regex(
        pattern = """\b(please|kindly|hey|ok|okay|jarvis|assistant|zara|jara|bhai|yaar|ji)\b""",
        option = RegexOption.IGNORE_CASE
    )
    private val hindiPoliteRegex = Regex("""(कृपया|ज़रा|जरा|जी)""")
    private val trailingPunctuationRegex = Regex("""[\p{Punct}।]+$""")
    private val leadingPunctuationRegex = Regex("""^[\p{Punct}।]+""")
    private val whitespaceRegex = Regex("""\s+""")

    fun parse(rawInput: String): VoiceCommand {
        val rawTrimmed = rawInput.trim()
        if (rawTrimmed.isEmpty()) {
            return VoiceCommand.Unknown("")
        }

        // 1. Check "type / write / likho" first on raw input so inner command words aren't stripped or misrouted.
        parseTypeCommand(rawTrimmed)?.let { return it }

        val normalized = normalize(rawTrimmed)
        if (normalized.isEmpty()) {
            return VoiceCommand.Unknown(rawTrimmed)
        }

        // 2. Stop listening / Help
        if (isStopListening(normalized)) {
            return VoiceCommand.StopListening
        }
        if (isHelpCommand(normalized)) {
            return VoiceCommand.Help
        }

        // 3. Torch / Flashlight
        parseTorch(normalized)?.let { return it }

        // 4. Volume controls
        parseVolume(normalized)?.let { return it }

        // 5. Settings intents (before OpenApp so "wifi settings kholo" maps to Settings)
        parseSettings(normalized)?.let { return it }

        // 6. Global navigation & system actions
        parseNavigation(normalized)?.let { return it }

        // 7. Scrolling
        parseScroll(normalized)?.let { return it }

        // 8. Tap / Click target
        parseTap(normalized)?.let { return it }

        // 9. Open App
        parseOpenApp(normalized)?.let { return it }

        return VoiceCommand.Unknown(rawTrimmed)
    }

    fun describe(command: VoiceCommand): String = when (command) {
        is VoiceCommand.OpenApp -> "Open app: ${command.appQuery}"
        is VoiceCommand.Navigate -> "Navigate: ${command.target.name.lowercase().replace('_', ' ')}"
        is VoiceCommand.Scroll -> "Scroll ${command.direction.name.lowercase()}"
        is VoiceCommand.TapTarget -> "Tap: \"${command.targetText}\""
        is VoiceCommand.TypeText -> "Type: \"${command.text}\""
        is VoiceCommand.Volume -> "Volume: ${command.action.name.lowercase()}"
        is VoiceCommand.Torch -> when (command.enabled) {
            true -> "Torch: ON"
            false -> "Torch: OFF"
            null -> "Torch: TOGGLE"
        }
        is VoiceCommand.OpenSettings -> "Settings: ${command.section.name.lowercase()}"
        VoiceCommand.StopListening -> "Stop listening"
        VoiceCommand.Help -> "Show help"
        is VoiceCommand.Unknown -> "Unrecognized command"
    }

    private fun normalize(input: String): String {
        return input
            .lowercase(Locale.ROOT)
            .replace(leadingPunctuationRegex, "")
            .replace(trailingPunctuationRegex, "")
            .replace(politeWordsRegex, " ")
            .replace(hindiPoliteRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()
    }

    private fun parseTypeCommand(raw: String): VoiceCommand.TypeText? {
        val prefixPatterns = listOf(
            Regex("""^(?:please\s+)?(?:type\s+text|type\s+karo|type|write|enter\s+text|input\s+text|likho|लिखो|टाइप\s+करो|टाइप)\s+(.+)$""", RegexOption.IGNORE_CASE)
        )
        for (pattern in prefixPatterns) {
            val match = pattern.find(raw)
            if (match != null) {
                val payload = match.groupValues[1].trim()
                if (payload.isNotEmpty()) {
                    return VoiceCommand.TypeText(payload)
                }
            }
        }

        val suffixPatterns = listOf(
            Regex("""^(.+?)\s+(?:type\s+karo|likho|लिखो|टाइप\s+करो)$""", RegexOption.IGNORE_CASE)
        )
        for (pattern in suffixPatterns) {
            val match = pattern.find(raw)
            if (match != null) {
                val payload = match.groupValues[1].trim()
                if (payload.isNotEmpty()) {
                    return VoiceCommand.TypeText(payload)
                }
            }
        }

        return null
    }

    private fun isStopListening(text: String): Boolean {
        return text in setOf(
            "stop listening",
            "stop voice",
            "stop mic",
            "listening band karo",
            "sunna band karo",
            "band karo",
            "chup raho",
            "chup",
            "सुनना बंद करो",
            "बंद करो"
        )
    }

    private fun isHelpCommand(text: String): Boolean {
        return text in setOf(
            "help",
            "what can you do",
            "show commands",
            "commands",
            "madad",
            "commands dikhao",
            "मदद",
            "कमांड्स दिखाओ"
        )
    }

    private fun parseTorch(text: String): VoiceCommand.Torch? {
        val hasTorchWord = containsAnyWord(
            text,
            "torch", "flashlight", "flash", "light", "टॉर्च", "फ्लैश", "फ्लैशलाइट", "लाइट", "बत्ती"
        )
        if (!hasTorchWord) return null

        // Avoid matching "display brightness" or "light mode" unless it's explicitly torch/flash/batti
        val explicitTorch = containsAnyWord(
            text,
            "torch", "flashlight", "flash", "टॉर्च", "फ्लैश", "फ्लैशलाइट", "बत्ती"
        ) || text.contains("flash light")
        if (!explicitTorch) return null

        val turnOn = containsAnyWord(
            text,
            "on", "enable", "start", "open", "jalao", "jala", "chalu", "kholo", "ऑन", "जलाओ", "चालू"
        )
        val turnOff = containsAnyWord(
            text,
            "off", "disable", "stop", "close", "band", "bujhao", "bujha", "ऑफ", "बंद", "बुझाओ"
        )

        return when {
            turnOn && !turnOff -> VoiceCommand.Torch(enabled = true)
            turnOff && !turnOn -> VoiceCommand.Torch(enabled = false)
            else -> VoiceCommand.Torch(enabled = null)
        }
    }

    private fun parseVolume(text: String): VoiceCommand.Volume? {
        if (text in setOf("mute", "mute karo", "awaz band karo", "aawaz band karo", "silent", "म्यूट", "आवाज बंद करो")) {
            return VoiceCommand.Volume(VolumeAction.MUTE)
        }
        if (text in setOf("unmute", "unmute karo", "awaz chalu karo", "aawaz chalu karo", "अनम्यूट")) {
            return VoiceCommand.Volume(VolumeAction.UNMUTE)
        }
        if (text in setOf("louder", "volume up", "increase volume")) {
            return VoiceCommand.Volume(VolumeAction.UP)
        }
        if (text in setOf("quieter", "volume down", "decrease volume")) {
            return VoiceCommand.Volume(VolumeAction.DOWN)
        }

        val hasVolumeKeyword = containsAnyWord(
            text,
            "volume", "sound", "audio", "awaz", "aawaz", "awaaz", "वॉल्यूम", "आवाज", "आवाज़", "साउंड"
        )
        if (!hasVolumeKeyword) return null

        return when {
            containsAnyWord(text, "unmute", "chalu", "अनम्यूट", "चालू") ->
                VoiceCommand.Volume(VolumeAction.UNMUTE)
            containsAnyWord(text, "mute", "silent", "zero", "band", "म्यूट", "बंद") ->
                VoiceCommand.Volume(VolumeAction.MUTE)
            containsAnyWord(text, "max", "full", "maximum", "पूरा", "फुल") ->
                VoiceCommand.Volume(VolumeAction.MAX)
            containsAnyWord(
                text,
                "up", "increase", "raise", "high", "higher", "louder", "more",
                "badhao", "badha", "tez", "jyada", "zyada", "upar",
                "बढ़ाओ", "बढाओ", "तेज", "ज्यादा", "ऊपर"
            ) -> VoiceCommand.Volume(VolumeAction.UP)
            containsAnyWord(
                text,
                "down", "decrease", "lower", "low", "quieter", "less",
                "kam", "dheemi", "dhimi", "dheema", "ghatao", "neeche", "niche",
                "कम", "धीमी", "घटाओ", "नीचे"
            ) -> VoiceCommand.Volume(VolumeAction.DOWN)
            else -> null
        }
    }

    private fun parseSettings(text: String): VoiceCommand.OpenSettings? {
        val mentionsSettings = containsAnyWord(text, "settings", "setting", "सेटिंग्स", "सेटिंग")
        val mentionsOpen = containsAnyWord(text, "open", "show", "go", "kholo", "dikhao", "chalu", "खोलो", "दिखाओ")

        if (containsAnyWord(text, "wifi", "wi-fi", "वाईफाई", "वाई-फाई") || text.contains("wi fi")) {
            if (mentionsSettings || mentionsOpen || text in setOf("wifi", "wi-fi", "wi fi", "वाईफाई")) {
                return VoiceCommand.OpenSettings(SettingsSection.WIFI)
            }
        }
        if (containsAnyWord(text, "bluetooth", "ब्लूटूथ")) {
            if (mentionsSettings || mentionsOpen || text in setOf("bluetooth", "ब्लूटूथ")) {
                return VoiceCommand.OpenSettings(SettingsSection.BLUETOOTH)
            }
        }
        if (containsAnyWord(text, "accessibility", "एक्सेसिबिलिटी")) {
            if (mentionsSettings || mentionsOpen || text in setOf("accessibility", "एक्सेसिबिलिटी")) {
                return VoiceCommand.OpenSettings(SettingsSection.ACCESSIBILITY)
            }
        }
        if (containsAnyWord(text, "display", "brightness", "डिस्प्ले", "ब्राइटनेस")) {
            if (mentionsSettings || mentionsOpen) {
                return VoiceCommand.OpenSettings(SettingsSection.DISPLAY)
            }
        }
        if (mentionsSettings && containsAnyWord(text, "sound", "audio", "साउंड")) {
            return VoiceCommand.OpenSettings(SettingsSection.SOUND)
        }
        if (mentionsSettings && containsAnyWord(text, "app", "apps", "application", "ऐप्स")) {
            return VoiceCommand.OpenSettings(SettingsSection.APPS)
        }
        if (text in setOf("settings", "open settings", "settings kholo", "kholo settings", "सेटिंग्स", "सेटिंग्स खोलो")) {
            return VoiceCommand.OpenSettings(SettingsSection.GENERAL)
        }
        return null
    }

    private fun parseNavigation(text: String): VoiceCommand.Navigate? {
        return when {
            text in setOf(
                "take screenshot", "take a screenshot", "screenshot", "capture screen",
                "screenshot lo", "screenshot lelo", "screenshot le lo", "screenshot khicho",
                "स्क्रीनशॉट", "स्क्रीनशॉट लो"
            ) -> VoiceCommand.Navigate(NavigationTarget.SCREENSHOT)

            text in setOf(
                "lock screen", "lock phone", "lock device", "screen lock",
                "phone lock karo", "screen lock karo", "lock karo",
                "लॉक स्क्रीन", "स्क्रीन लॉक", "फोन लॉक करो"
            ) -> VoiceCommand.Navigate(NavigationTarget.LOCK_SCREEN)

            text in setOf(
                "quick settings", "open quick settings", "show quick settings",
                "quick panel", "control center", "quick settings kholo",
                "क्विक सेटिंग्स", "क्विक सेटिंग्स खोलो"
            ) -> VoiceCommand.Navigate(NavigationTarget.QUICK_SETTINGS)

            text in setOf(
                "notifications", "notification", "open notifications", "show notifications",
                "notification panel", "notification dikhao", "notification kholo",
                "notifications kholo", "नोटिफिकेशन", "नोटिफिकेशन खोलो", "नोटिफिकेशन दिखाओ"
            ) -> VoiceCommand.Navigate(NavigationTarget.NOTIFICATIONS)

            text in setOf(
                "recents", "recent", "recent apps", "open recents", "show recents",
                "app switcher", "recent dikhao", "recent apps dikhao", "recent kholo",
                "रीसेंट", "रीसेंट ऐप्स"
            ) -> VoiceCommand.Navigate(NavigationTarget.RECENTS)

            text in setOf(
                "home", "go home", "go to home", "home screen",
                "home jao", "ghar jao", "home pe jao", "home par jao",
                "होम", "होम जाओ"
            ) -> VoiceCommand.Navigate(NavigationTarget.HOME)

            text in setOf(
                "back", "go back", "navigate back", "step back",
                "back jao", "piche jao", "peeche jao", "wapas jao", "vapas jao", "piche",
                "बैक", "वापस जाओ", "पीछे जाओ"
            ) -> VoiceCommand.Navigate(NavigationTarget.BACK)

            else -> null
        }
    }

    private fun parseScroll(text: String): VoiceCommand.Scroll? {
        val hasScrollVerb = containsAnyWord(
            text,
            "scroll", "swipe", "slide", "move", "page", "jao", "karo", "स्क्रॉल", "स्वाइप", "जाओ", "करो"
        )
        if (!hasScrollVerb && text !in setOf(
                "up", "down", "left", "right", "upar", "niche", "neeche", "ऊपर", "नीचे"
            )
        ) {
            return null
        }

        return when {
            containsAnyWord(text, "down", "niche", "neeche", "नीचे") ->
                VoiceCommand.Scroll(ScrollDirection.DOWN)
            containsAnyWord(text, "up", "upar", "ऊपर") ->
                VoiceCommand.Scroll(ScrollDirection.UP)
            containsAnyWord(text, "left", "baaye", "baye", "baayein", "बाएं", "बाएँ") ->
                VoiceCommand.Scroll(ScrollDirection.LEFT)
            containsAnyWord(text, "right", "daaye", "daye", "daayein", "दाएं", "दाएँ") ->
                VoiceCommand.Scroll(ScrollDirection.RIGHT)
            else -> null
        }
    }

    private fun parseTap(text: String): VoiceCommand.TapTarget? {
        val prefixPatterns = listOf(
            Regex("""^(?:tap\s+on|tap|click\s+on|click|press\s+on|press|select|hit)\s+(.+)$"""),
            Regex("""^(?:tap\s+karo|click\s+karo|dabao|दबाओ|टैप\s+करो|टैप|क्लिक\s+करो|क्लिक)\s+(.+)$""")
        )
        for (pattern in prefixPatterns) {
            pattern.find(text)?.let { match ->
                val target = cleanTarget(match.groupValues[1])
                if (target.isNotEmpty()) return VoiceCommand.TapTarget(target)
            }
        }

        val suffixPatterns = listOf(
            Regex("""^(.+?)\s+(?:par\s+tap\s+karo|pe\s+tap\s+karo|par\s+click\s+karo|pe\s+click\s+karo|tap\s+karo|click\s+karo|dabao|par\s+dabao|pe\s+dabao)$"""),
            Regex("""^(.+?)\s+(?:पर\s+टैप\s+करो|पर\s+क्लिक\s+करो|टैप\s+करो|क्लिक\s+करो|दबाओ)$""")
        )
        for (pattern in suffixPatterns) {
            pattern.find(text)?.let { match ->
                val target = cleanTarget(match.groupValues[1])
                if (target.isNotEmpty()) return VoiceCommand.TapTarget(target)
            }
        }
        return null
    }

    private fun parseOpenApp(text: String): VoiceCommand.OpenApp? {
        val prefixPatterns = listOf(
            Regex("""^(?:open|launch|start|run)\s+(?:the\s+|app\s+)?(.+?)(?:\s+app)?$"""),
            Regex("""^(?:kholo|chalu\s+karo|chalao|खोलो|चालू\s+करो|चलाओ)\s+(.+?)(?:\s+(?:app|ऐप))?$""")
        )
        for (pattern in prefixPatterns) {
            pattern.find(text)?.let { match ->
                val app = cleanTarget(match.groupValues[1])
                if (app.isNotEmpty()) return VoiceCommand.OpenApp(app)
            }
        }

        val suffixPatterns = listOf(
            Regex("""^(.+?)\s+(?:app\s+)?(?:kholo|open\s+karo|launch\s+karo|chalu\s+karo|chalao)$"""),
            Regex("""^(.+?)\s+(?:ऐप\s+)?(?:खोलो|ओपन\s+करो|चालू\s+करो|चलाओ)$""")
        )
        for (pattern in suffixPatterns) {
            pattern.find(text)?.let { match ->
                val app = cleanTarget(match.groupValues[1])
                if (app.isNotEmpty()) return VoiceCommand.OpenApp(app)
            }
        }

        return null
    }

    private fun cleanTarget(raw: String): String {
        return raw
            .replace(Regex("""^(the|a|an)\s+"""), "")
            .replace(Regex("""\s+(button|icon|option|tab|app)$"""), "")
            .trim()
    }

    private fun containsAnyWord(text: String, vararg words: String): Boolean {
        val tokens = text.split(' ').filter { it.isNotEmpty() }.toSet()
        return words.any { word ->
            if (' ' in word) text.contains(word) else word in tokens || text.contains(word)
        }
    }
}
