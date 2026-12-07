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
        pattern = """\b(please|kindly|hey|jarvis|assistant|zara|jara|bhai\s+please|yaar)\b""",
        option = RegexOption.IGNORE_CASE
    )
    private val wakePrefixRegex = Regex(
        pattern = """^(?:hey\s+|ok\s+|okay\s+)?jarvis[\s,:-]*""",
        option = RegexOption.IGNORE_CASE
    )
    private val hindiPoliteRegex = Regex("""(कृपया|ज़रा|जरा|जार्विस|जी)""")
    private val trailingPunctuationRegex = Regex("""[\p{Punct}।]+$""")
    private val leadingPunctuationRegex = Regex("""^[\p{Punct}।]+""")
    private val whitespaceRegex = Regex("""\s+""")

    fun parse(rawInput: String): VoiceCommand {
        val rawTrimmed = rawInput.trim().replace(wakePrefixRegex, "").trim()
        if (rawTrimmed.isEmpty()) {
            return VoiceCommand.Unknown("")
        }

        // 1. Check "type / write / likho" first on raw input so inner command words aren't stripped or misrouted.
        parseTypeCommand(rawTrimmed)?.let { return it }

        val normalized = normalize(rawTrimmed)
        if (normalized.isEmpty()) {
            return VoiceCommand.Unknown(rawTrimmed)
        }

        // 2. Conversational confirmation / cancellation
        if (isConfirmCommand(normalized)) {
            return VoiceCommand.ConfirmAction
        }
        if (isCancelCommand(normalized)) {
            return VoiceCommand.CancelAction
        }

        // 3. Stop listening / Help
        if (isStopListening(normalized)) {
            return VoiceCommand.StopListening
        }
        if (isHelpCommand(normalized)) {
            return VoiceCommand.Help
        }

        // 4. Global navigation & system actions (before CallContact so "phone lock karo" isn't treated as calling)
        parseNavigation(normalized)?.let { return it }

        // 5. Conversational Messaging & Calling (before generic OpenApp/Settings)
        parseSendMessage(rawTrimmed, normalized)?.let { return it }
        parseCallContact(normalized)?.let { return it }

        // 6. Weather & Time queries
        parseWeather(normalized)?.let { return it }
        if (isTimeCommand(normalized)) {
            return VoiceCommand.GetTime
        }

        // 7. Torch / Flashlight
        parseTorch(normalized)?.let { return it }

        // 8. Volume controls
        parseVolume(normalized)?.let { return it }

        // 9. Settings intents (before OpenApp so "wifi settings kholo" maps to Settings)
        parseSettings(normalized)?.let { return it }

        // 10. Scrolling
        parseScroll(normalized)?.let { return it }

        // 11. Tap / Click target
        parseTap(normalized)?.let { return it }

        // 12. Open App
        parseOpenApp(normalized)?.let { return it }

        return VoiceCommand.Unknown(rawTrimmed)
    }

    fun describe(command: VoiceCommand): String = when (command) {
        is VoiceCommand.OpenApp -> "Open app: ${command.appQuery}"
        is VoiceCommand.CloseApp -> "Close app: ${command.appQuery ?: "current"}"
        is VoiceCommand.SearchInApp -> "Search${command.appQuery?.let { " in $it" } ?: ""}: \"${command.query}\""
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
        is VoiceCommand.CallContact -> "Call: ${command.contactQuery}"
        is VoiceCommand.SendWhatsAppMessage -> if (command.messageText.isNullOrBlank()) {
            "WhatsApp message to: ${command.contactQuery}"
        } else {
            "WhatsApp to ${command.contactQuery}: \"${command.messageText}\""
        }
        is VoiceCommand.OpenWhatsAppChat -> "Open WhatsApp chat: ${command.contactQuery}"
        is VoiceCommand.ComposeSms -> "SMS to ${command.contactQuery}"
        is VoiceCommand.ComposeEmail -> "Email draft: ${command.recipientQuery}"
        VoiceCommand.OpenContacts -> "Open contacts"
        VoiceCommand.GetBatteryStatus -> "Battery status"
        VoiceCommand.GetDeviceInfo -> "Device info"
        is VoiceCommand.GetWeather -> if (command.cityQuery.isNullOrBlank()) {
            "Weather check"
        } else {
            "Weather in ${command.cityQuery}"
        }
        VoiceCommand.GetTime -> "Current time"
        VoiceCommand.GetDate -> "Today's date"
        is VoiceCommand.SetAlarm -> "Alarm: ${String.format(Locale.US, "%02d:%02d", command.hour24, command.minute)}"
        is VoiceCommand.SetTimer -> "Timer: ${command.durationSeconds}s"
        is VoiceCommand.SetReminder -> "Reminder: ${command.title}"
        is VoiceCommand.ManageTask -> "Task (${command.action.name.lowercase()}): ${command.title ?: "list"}"
        is VoiceCommand.Brightness -> "Brightness: ${command.action.name.lowercase()}"
        is VoiceCommand.MediaControl -> "Media: ${command.action.name.lowercase()}"
        is VoiceCommand.NavigateMaps -> "Navigate: ${command.destination}"
        is VoiceCommand.ReadNotifications -> "Read notifications${command.filterApp?.let { " ($it)" } ?: ""}"
        VoiceCommand.ReadScreen -> "Read screen content"
        VoiceCommand.ClearMemory -> "Clear memory"
        VoiceCommand.WakeOnly -> "Wake word activated"
        VoiceCommand.StopSpeaking -> "Stop speaking"
        VoiceCommand.RepeatLastResponse -> "Repeat last response"
        is VoiceCommand.ChatReply -> "AI Chat response"
        is VoiceCommand.SelectOption -> "Select option #${command.index + 1}"
        VoiceCommand.ConfirmAction -> "Confirm"
        VoiceCommand.CancelAction -> "Cancel"
        VoiceCommand.StopListening -> "Stop listening"
        VoiceCommand.Help -> "Show help"
        is VoiceCommand.LearnAlias -> "Learn alias: \"${command.phrase}\" -> ${command.target.displayLabel}"
        is VoiceCommand.Unknown -> "Conversational / Unrecognized"
    }

    private fun normalize(input: String): String {
        return input
            .lowercase(Locale.ROOT)
            .replace(Regex("""[,।?!]+"""), " ")
            .replace(leadingPunctuationRegex, "")
            .replace(trailingPunctuationRegex, "")
            .replace(politeWordsRegex, " ")
            .replace(hindiPoliteRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()
    }

    private fun parseTypeCommand(raw: String): VoiceCommand.TypeText? {
        val prefixPatterns = listOf(
            Regex(
                """^(?:please\s+)?(?:type\s+text|type\s+karo|type|write|enter\s+text|input\s+text|likho|लिखो|टाइप\s+करो|टाइप)[\s,:-]+(.+)$""",
                RegexOption.IGNORE_CASE
            )
        )
        for (pattern in prefixPatterns) {
            val match = pattern.find(raw)
            if (match != null) {
                val payload = match.groupValues[1].trim().trimEnd('.', '।')
                if (payload.isNotEmpty()) {
                    return VoiceCommand.TypeText(payload)
                }
            }
        }

        val suffixPatterns = listOf(
            Regex("""^(.+?)\s+(?:type\s+karo|likho|लिखो|टाइप\s+करो)[.।]?$""", RegexOption.IGNORE_CASE)
        )
        for (pattern in suffixPatterns) {
            val match = pattern.find(raw)
            if (match != null) {
                val payload = match.groupValues[1].trim().trimEnd('.', '।')
                if (payload.isNotEmpty()) {
                    return VoiceCommand.TypeText(payload)
                }
            }
        }

        return null
    }

    private fun isConfirmCommand(text: String): Boolean {
        val confirmPhrases = setOf(
            "yes", "yeah", "yep", "yup", "sure", "ok", "okay", "confirm", "approved",
            "send", "send it", "do it", "place call", "call now", "go ahead",
            "haan", "ha", "haanji", "haanjee", "bhej do", "bhejo", "bhej", "kar do",
            "laga do", "lagao", "thik hai", "theek hai", "sahi hai",
            "हाँ", "हां", "भेज दो", "भेजो", "कर दो", "लगा दो", "ठीक है"
        )
        if (text in confirmPhrases) return true
        val prefixedConfirmPhrases = confirmPhrases + setOf(
            "call", "call karo", "call kar do", "call lagao", "call laga do", "dial", "dial it",
            "send message", "message bhejo", "कॉल करो", "कॉल लगाओ", "कॉल कर दो", "मैसेज भेजो"
        )
        val withoutPrefix = text.replace(
            Regex("""^(?:yes|yeah|ok|okay|sure|haan|ha|haanji|हाँ|हां|ठीक\s+है)\s+"""),
            ""
        ).trim()
        return withoutPrefix != text && withoutPrefix in prefixedConfirmPhrases
    }

    private fun isCancelCommand(text: String): Boolean {
        val cancelPhrases = setOf(
            "no", "nope", "nah", "cancel", "abort", "never mind", "nevermind",
            "dont send", "don't send", "do not send", "stop it",
            "nahi", "nahin", "mat bhejo", "mat karo", "cancel karo", "rehne do", "rahne do", "ruko",
            "नहीं", "मत भेजो", "मत करो", "रद्द करो", "कैंसल", "रहने दो", "रुको"
        )
        if (text in cancelPhrases) return true
        val withoutPrefix = text.replace(
            Regex("""^(?:no|nope|nahi|nahin|नहीं)\s+"""),
            ""
        ).trim()
        return withoutPrefix in cancelPhrases
    }

    private fun parseSendMessage(raw: String, normalized: String): VoiceCommand.SendWhatsAppMessage? {
        // English with body: "Send a message to Suraj saying I am coming home"
        val englishWithBody = listOf(
            Regex(
                """^(?:please\s+)?(?:send\s+(?:a\s+)?(?:whatsapp\s+)?message\s+to|whatsapp\s+(?:message\s+)?to|message)\s+(.+?)\s+(?:saying|that|with\s+text|message)\s+(.+)$""",
                RegexOption.IGNORE_CASE
            )
        )
        for (pattern in englishWithBody) {
            pattern.find(raw)?.let { m ->
                val contact = cleanContactQuery(m.groupValues[1])
                val body = m.groupValues[2].trim().trimEnd('.', '।')
                if (contact.isNotEmpty() && body.isNotEmpty()) {
                    return VoiceCommand.SendWhatsAppMessage(contact, body)
                }
            }
        }

        // Hinglish/Hindi with body: "Suraj bhai ko message bhejo ki main ghar aa raha hoon"
        val hindiWithBody = listOf(
            Regex(
                """^(.+?)\s+(?:ko|को)\s+(?:whatsapp\s+|व्हाट्सएप\s+)?(?:message|msg|मैसेज|संदेश)\s+(?:bhejo|bhej\s+do|karo|likho|भेजो|भेज\s+दो|करो)\s+(?:ki|that|कि)\s+(.+)$""",
                RegexOption.IGNORE_CASE
            )
        )
        for (pattern in hindiWithBody) {
            pattern.find(raw)?.let { m ->
                val contact = cleanContactQuery(m.groupValues[1])
                val body = m.groupValues[2].trim().trimEnd('.', '।')
                if (contact.isNotEmpty() && body.isNotEmpty()) {
                    return VoiceCommand.SendWhatsAppMessage(contact, body)
                }
            }
        }

        // English without body: "Send a WhatsApp message to Suraj" / "Message Suraj"
        val nonRecipientTokens = setOf(
            "bhejo", "bhej", "bhej do", "bhejna", "bhejna hai", "karo", "kar do",
            "karna", "karna hai", "send", "send karo", "likho", "please", "pls"
        )
        val englishNoBody = listOf(
            Regex("""^(?:send\s+(?:a\s+)?(?:whatsapp\s+)?message\s+to|whatsapp\s+(?:message\s+)?to|text|message)\s+(.+)$""")
        )
        for (pattern in englishNoBody) {
            pattern.find(normalized)?.let { m ->
                val rawGroup = m.groupValues[1].trim()
                if (rawGroup in nonRecipientTokens ||
                    rawGroup.endsWith(" ko") || rawGroup.endsWith(" को") ||
                    rawGroup.startsWith("bhejo ") || rawGroup.startsWith("karo ") ||
                    rawGroup.startsWith("karna ")
                ) {
                    return null
                }
                val contact = cleanContactQuery(rawGroup)
                if (contact.isNotEmpty() && contact !in nonRecipientTokens) {
                    return VoiceCommand.SendWhatsAppMessage(contact, null)
                }
            }
        }

        // Hinglish/Hindi without body: "Suraj bhai ko WhatsApp message bhejo" / "Suraj ko message karo"
        val hindiNoBody = listOf(
            Regex("""^(.+?)\s+(?:ko|को)\s+(?:whatsapp\s+|व्हाट्सएप\s+)?(?:message|msg|मैसेज|संदेश)\s+(?:bhejo|bhej\s+do|karo|bhejna\s+hai|भेजो|भेज\s+दो|करो|भेजना\s+है)$"""),
            Regex("""^(.+?)\s+(?:ko|को)\s+(?:whatsapp|व्हाट्सएप)\s+(?:karo|bhejo|करो|भेजो)$""")
        )
        for (pattern in hindiNoBody) {
            pattern.find(normalized)?.let { m ->
                val contact = cleanContactQuery(m.groupValues[1])
                if (contact.isNotEmpty()) {
                    return VoiceCommand.SendWhatsAppMessage(contact, null)
                }
            }
        }

        return null
    }

    private fun parseCallContact(text: String): VoiceCommand.CallContact? {
        val hindiPatterns = listOf(
            Regex("""^(.+?)\s+(?:ko|को)\s+(?:call|phone|कॉल|फ़ोन|फोन)\s+(?:karo|karna\s+hai|lagao|lagana\s+hai|laga\s+do|mila|milao|करो|लगाओ|लगा\s+दो|मिलाओ)$"""),
            Regex("""^(?:call\s+karo|call\s+karna\s+hai|phone\s+lagao|कॉल\s+करो|फोन\s+लगाओ)\s+(.+?)(?:\s+(?:ko|को))?$""")
        )
        for (pattern in hindiPatterns) {
            pattern.find(text)?.let { m ->
                val contact = cleanContactQuery(m.groupValues[1])
                if (contact.isNotEmpty()) return VoiceCommand.CallContact(contact)
            }
        }

        val nonCallTargets = setOf(
            "karo", "karna", "karna hai", "lagao", "lagana", "lagana hai", "laga do",
            "silent", "mute", "unmute", "lock", "unlock", "restart", "reboot", "band"
        )
        val englishPatterns = listOf(
            Regex("""^(call|dial|phone|ring)\s+(?:to\s+)?(.+)$""")
        )
        for (pattern in englishPatterns) {
            pattern.find(text)?.let { m ->
                val verb = m.groupValues[1].trim()
                val rawTarget = m.groupValues[2].trim()
                if (rawTarget in nonCallTargets ||
                    rawTarget.startsWith("karo ") || rawTarget.startsWith("karna ") ||
                    rawTarget.startsWith("lagao ") || rawTarget.startsWith("lagana ") ||
                    rawTarget.endsWith(" ko") || rawTarget.endsWith(" को")
                ) {
                    return null
                }
                if (verb == "phone" && (
                        rawTarget.startsWith("me ") || rawTarget.startsWith("mein ") ||
                            rawTarget.startsWith("ki ") || rawTarget.startsWith("ka ") ||
                            rawTarget.startsWith("ke ") || rawTarget.startsWith("par ") ||
                            rawTarget.startsWith("pe ") || rawTarget.startsWith("silent") ||
                            rawTarget.startsWith("mute") || rawTarget.startsWith("band") ||
                            rawTarget.startsWith("restart") || rawTarget.contains("battery") ||
                            rawTarget.contains("charge") || rawTarget.contains("setting")
                        )
                ) {
                    return null
                }
                val contact = cleanContactQuery(rawTarget)
                if (contact.isNotEmpty() && contact !in nonCallTargets) {
                    return VoiceCommand.CallContact(contact)
                }
            }
        }
        return null
    }

    private fun parseWeather(text: String): VoiceCommand.GetWeather? {
        if (containsAnyWord(text, "search", "dhundo", "dhundho", "find", "खोजो", "सर्च")) {
            return null
        }
        val hasWeatherWord = containsAnyWord(text, "weather", "mausam", "मौसम", "temperature")
        if (!hasWeatherWord) return null

        val cityPatterns = listOf(
            Regex("""^(.+?)\s+(?:ka|ki|ke|का|की|के)\s+(?:weather|mausam|मौसम).*$"""),
            Regex("""^(?:weather|mausam|मौसम)\s+(?:in|of|for|at)\s+(.+)$""")
        )
        for (pattern in cityPatterns) {
            pattern.find(text)?.let { m ->
                val candidate = m.groupValues[1]
                    .replace(
                        Regex("""^(mujhe|aaj|today|abhi|tell\s+me|what\s+is|whats|what's|show|check|the|आज|अभी|मुझे|यहाँ|इधर|कल)\s*"""),
                        ""
                    )
                    .trim()
                if (candidate.isNotEmpty() &&
                    candidate !in setOf(
                        "mujhe", "aaj", "today", "abhi", "tell me", "what is", "whats", "what's", "kaisa", "कैसा",
                        "आज", "अभी", "मुझे", "यहाँ", "इधर", "कल", "आजकल"
                    )
                ) {
                    return VoiceCommand.GetWeather(candidate)
                }
            }
        }
        return VoiceCommand.GetWeather(null)
    }

    private fun isTimeCommand(text: String): Boolean {
        if (text in setOf(
                "time", "what's the time", "whats the time", "what is the time",
                "what time is it", "tell me the time", "current time",
                "time kya hua", "time kya hua hai", "time batao", "abhi time kya hai",
                "kitne baje", "kitne baje hain", "abhi kitne baje hain", "samay kya hua hai",
                "समय क्या हुआ है", "कितने बजे हैं", "टाइम बताओ", "अभी कितने बजे हैं"
            )
        ) {
            return true
        }
        val hasTimeWord = containsAnyWord(text, "time", "samay", "waqt", "baje", "समय", "वक्त", "बजे", "टाइम")
        val hasQuestionOrVerb = containsAnyWord(text, "what", "whats", "what's", "tell", "batao", "kya", "kitne", "बताओ", "क्या", "कितने")
        return hasTimeWord && hasQuestionOrVerb
    }

    private fun cleanContactQuery(raw: String): String {
        return raw
            .replace(Regex("""^(?:(?:whatsapp|व्हाट्सएप)\s+(?:par|pe|mein|me|पर|पे|में)\s+|on\s+whatsapp\s+|via\s+whatsapp\s+)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^(?:my|the|mere|meri|mera|मेरे|मेरी|मेरा)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^(?:dost|friend|mitr|yaar|दोस्त|मित्र)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""[\p{Punct}।]+$"""), "")
            .trim()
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
        if (containsAnyWord(text, "battery saver", "power saving") || text.contains("battery saver")) {
            if (mentionsSettings || mentionsOpen || text.contains("battery saver")) {
                return VoiceCommand.OpenSettings(SettingsSection.BATTERY_SAVER)
            }
        }
        if (text.contains("mobile data") || text.contains("cellular") || text.contains("data settings")) {
            if (mentionsSettings || mentionsOpen) {
                return VoiceCommand.OpenSettings(SettingsSection.MOBILE_DATA)
            }
        }
        if (mentionsSettings && (
                mentionsOpen ||
                    containsAnyWord(text, "jao", "जाओ", "chalo", "चलो", "chalao", "switch") ||
                    text in setOf("settings", "setting", "सेटिंग्स", "सेटिंग")
                )
        ) {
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
        val tokens = text.split(' ').filter { it.isNotEmpty() }.toSet()
        val hasScrollVerb = tokens.any {
            it in setOf("scroll", "swipe", "slide", "move", "page", "jao", "karo", "स्क्रॉल", "स्वाइप", "जाओ", "करो")
        }
        if (!hasScrollVerb && text !in setOf(
                "up", "down", "left", "right", "upar", "niche", "neeche", "ऊपर", "नीचे"
            )
        ) {
            return null
        }

        return when {
            tokens.any { it in setOf("down", "niche", "neeche", "नीचे") } ->
                VoiceCommand.Scroll(ScrollDirection.DOWN)
            tokens.any { it in setOf("up", "upar", "ऊपर") } ->
                VoiceCommand.Scroll(ScrollDirection.UP)
            tokens.any { it in setOf("left", "baaye", "baye", "baayein", "बाएं", "बाएँ") } ->
                VoiceCommand.Scroll(ScrollDirection.LEFT)
            tokens.any { it in setOf("right", "daaye", "daye", "daayein", "दाएं", "दाएँ") } ->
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
        val nonAppNavTargets = setOf(
            "home", "home screen", "back", "piche", "peeche", "recent", "recents",
            "recent apps", "notification", "notifications", "होम", "होम स्क्रीन", "वापस", "पीछे"
        )
        val prefixPatterns = listOf(
            Regex("""^(?:open|launch|start|run|go\s+to|switch\s+to|jump\s+to)\s+(?:the\s+|app\s+)?(.+?)(?:\s+app)?$"""),
            Regex("""^(?:kholo|chalu\s+karo|chalao|खोलो|चालू\s+करो|चलाओ)\s+(.+?)(?:\s+(?:app|ऐप))?$""")
        )
        for (pattern in prefixPatterns) {
            pattern.find(text)?.let { match ->
                val app = cleanTarget(match.groupValues[1])
                if (app.isNotEmpty() && app !in nonAppNavTargets) return VoiceCommand.OpenApp(app)
            }
        }

        val suffixPatterns = listOf(
            Regex("""^(.+?)\s+(?:(?:app|ऐप)\s+)?(?:(?:ko|को|mein|me|pe|par|में|पे|पर)\s+)?(?:kholo|open\s+karo|launch\s+karo|start\s+karo|chalu\s+karo|chalao)$"""),
            Regex("""^(.+?)\s+(?:(?:app|ऐप)\s+)?(?:(?:mein|me|pe|par)\s+jao)$"""),
            Regex("""^(.+?)\s+(?:(?:app|ऐप)\s+)?(?:(?:ko|को|में|पे|पर)\s+)?(?:खोलो|ओपन\s+करो|लॉन्च\s+करो|स्टार्ट\s+करो|चालू\s+करो|चलाओ)$"""),
            Regex("""^(.+?)\s+(?:(?:app|ऐप)\s+)?(?:(?:में|पे|पर)\s+जाओ)$""")
        )
        for (pattern in suffixPatterns) {
            pattern.find(text)?.let { match ->
                val app = cleanTarget(match.groupValues[1])
                if (app.isNotEmpty() && app !in nonAppNavTargets) return VoiceCommand.OpenApp(app)
            }
        }

        return null
    }

    private fun cleanTarget(raw: String): String {
        return raw
            .replace(Regex("""^(the|a|an)\s+"""), "")
            .replace(Regex("""\s+(button|icon|option|tab|app|ऐप|ko|को)$"""), "")
            .trim()
    }

    private fun containsAnyWord(text: String, vararg words: String): Boolean {
        val tokens = text.split(' ').filter { it.isNotEmpty() }.toSet()
        return words.any { word ->
            if (' ' in word) text.contains(word) else word in tokens || text.contains(word)
        }
    }
}
