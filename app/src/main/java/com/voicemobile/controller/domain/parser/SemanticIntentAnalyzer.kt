package com.voicemobile.controller.domain.parser

import com.voicemobile.controller.domain.model.CommandAlias
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.ExtractedEntities
import com.voicemobile.controller.domain.model.NavigationTarget
import com.voicemobile.controller.domain.model.SafeAliasTarget
import com.voicemobile.controller.domain.model.ScrollDirection
import com.voicemobile.controller.domain.model.SettingsSection
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.model.VolumeAction
import java.util.Locale

data class SemanticParseResult(
    val command: VoiceCommand,
    val entities: ExtractedEntities
)

/**
 * Local Semantic NLU engine that extracts intent and entities across English,
 * Hindi, Hinglish, Romanized Hindi, and casual everyday phrasing, correcting
 * STT mispronunciations and checking learned user aliases.
 */
object SemanticIntentAnalyzer {

    private val placeholderBodies = setOf(
        "kuch", "something", "anything", "msg", "message", "text", "ek message", "a message"
    )

    private val recipientPronouns = setOf(
        "unhe", "unko", "use", "usko", "him", "her", "them", "that contact", "same person"
    )

    fun analyze(
        rawInput: String,
        conversationState: ConversationState = ConversationState.Idle,
        lastContactName: String? = null,
        aliases: List<CommandAlias> = emptyList()
    ): SemanticParseResult {
        val wakeStripped = TextNormalizer.stripWakeWord(rawInput)
        val correctedRaw = TextNormalizer.correctPhonetics(wakeStripped)
        val norm = TextNormalizer.normalizeForNlu(rawInput)
        val contextName = conversationState::class.simpleName ?: "Idle"

        if (norm.isEmpty()) {
            return SemanticParseResult(
                VoiceCommand.Unknown(""),
                ExtractedEntities("Unknown", "none", previousContext = contextName)
            )
        }

        // 0. Check user-taught custom aliases first (safe allowlist only)
        AliasMatcher.match(correctedRaw, aliases)?.let { (alias, cmd) ->
            return SemanticParseResult(
                command = cmd,
                entities = ExtractedEntities(
                    intentName = cmd::class.simpleName ?: "AliasCommand",
                    action = "alias:${alias.target.name.lowercase(Locale.ROOT)}",
                    application = (cmd as? VoiceCommand.OpenApp)?.appQuery,
                    parameters = mapOf("alias" to alias.phrase),
                    previousContext = contextName,
                    source = "Learned Alias"
                )
            )
        }

        // 1. If awaiting contact disambiguation, check ordinal or name selection
        if (conversationState is ConversationState.AwaitingContactChoice) {
            parseSelectionOption(norm, conversationState.options)?.let { sel ->
                return SemanticParseResult(
                    command = sel,
                    entities = ExtractedEntities(
                        intentName = "SelectOption",
                        action = "select_contact",
                        contactName = sel.rawText,
                        parameters = mapOf("choiceIndex" to sel.index.toString()),
                        previousContext = contextName
                    )
                )
            }
        }

        // 1b. Voice Command Learning ("Jab main bolun batti jala to torch on karo") before strict parser
        parseVoiceLearnAlias(correctedRaw, norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 2. Preserve direct strict parser for exact/type commands first
        val baseParsed = VoiceCommandParser.parse(correctedRaw)
        if (baseParsed !is VoiceCommand.Unknown) {
            val refined = if (baseParsed is VoiceCommand.OpenApp &&
                baseParsed.appQuery.lowercase(Locale.ROOT) in setOf("contacts", "phonebook", "कॉन्टैक्ट्स")
            ) {
                VoiceCommand.OpenContacts
            } else {
                baseParsed
            }
            return SemanticParseResult(
                command = refined,
                entities = buildEntities(refined, contextName, "Local Semantic NLU")
            )
        }

        // 3. Conversational Capabilities / Help ("Tum kya kar sakte ho?", "What can you do?")
        if (isCapabilitiesQuestion(norm)) {
            val cmd = VoiceCommand.Help
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 4. Battery status ("Battery kitni hai?", "Phone me kitni battery bachi hai?")
        if (isBatteryQuery(norm)) {
            val cmd = VoiceCommand.GetBatteryStatus
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 5. Open Contacts ("Contacts kholo", "Phonebook dikhao")
        if (isOpenContactsQuery(norm)) {
            val cmd = VoiceCommand.OpenContacts
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 6. Search inside apps ("YouTube pe lofi search karo", "Search shoes on Amazon")
        parseSearchInApp(correctedRaw, norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 7. Close app ("YouTube band karo", "Close this app")
        parseCloseApp(norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 8. Flexible WhatsApp / Messaging Intent ("WhatsApp par Suraj bhai ko message bhejo",
        //    "Message bhejo Suraj ko", "Message bhejo", "Mere bhai ko WhatsApp pe kuch bhejna hai")
        parseFlexibleWhatsApp(correctedRaw, norm, lastContactName)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 9. Flexible Calling Intent ("Unhe call karo", "Bhai ko phone lagana hai")
        parseFlexibleCall(norm, lastContactName)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 10. Casual Open App / Navigation / Volume / Torch / Weather / Time
        parseFlexibleMisc(norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        return SemanticParseResult(
            command = VoiceCommand.Unknown(wakeStripped),
            entities = ExtractedEntities(
                intentName = "Unknown",
                action = "unknown",
                previousContext = contextName,
                missingFields = listOf("intent")
            )
        )
    }

    fun buildEntities(
        command: VoiceCommand,
        previousContext: String = "Idle",
        source: String = "Local Semantic NLU"
    ): ExtractedEntities = when (command) {
        is VoiceCommand.SendWhatsAppMessage -> ExtractedEntities(
            intentName = "SendWhatsAppMessage",
            action = "send_whatsapp_message",
            application = "WhatsApp",
            contactName = command.contactQuery.ifBlank { null },
            messageContent = command.messageText?.takeIf { it.isNotBlank() },
            previousContext = previousContext,
            missingFields = buildList {
                if (command.contactQuery.isBlank()) add("contactName")
                if (command.messageText.isNullOrBlank()) add("messageContent")
            },
            source = source
        )
        is VoiceCommand.CallContact -> ExtractedEntities(
            intentName = "CallContact",
            action = "place_call",
            application = "Phone",
            contactName = command.contactQuery.ifBlank { null },
            phoneNumber = command.contactQuery.takeIf { it.any(Char::isDigit) },
            previousContext = previousContext,
            missingFields = if (command.contactQuery.isBlank()) listOf("contactName") else emptyList(),
            source = source
        )
        is VoiceCommand.OpenApp -> ExtractedEntities(
            intentName = "OpenApp",
            action = "open_app",
            application = command.appQuery,
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.CloseApp -> ExtractedEntities(
            intentName = "CloseApp",
            action = "close_app",
            application = command.appQuery ?: "current_app",
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.SearchInApp -> ExtractedEntities(
            intentName = "SearchInApp",
            action = "search_in_app",
            application = command.appQuery,
            searchQuery = command.query,
            previousContext = previousContext,
            missingFields = if (command.query.isBlank()) listOf("searchQuery") else emptyList(),
            source = source
        )
        is VoiceCommand.GetWeather -> ExtractedEntities(
            intentName = "GetWeather",
            action = "get_weather",
            parameters = command.cityQuery?.let { mapOf("city" to it) } ?: emptyMap(),
            previousContext = previousContext,
            source = source
        )
        VoiceCommand.GetBatteryStatus -> ExtractedEntities(
            intentName = "GetBatteryStatus",
            action = "get_battery",
            previousContext = previousContext,
            source = source
        )
        VoiceCommand.GetTime -> ExtractedEntities(
            intentName = "GetTime",
            action = "get_time",
            previousContext = previousContext,
            source = source
        )
        VoiceCommand.OpenContacts -> ExtractedEntities(
            intentName = "OpenContacts",
            action = "open_contacts",
            application = "Contacts",
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.Navigate -> ExtractedEntities(
            intentName = "Navigate",
            action = "navigate_${command.target.name.lowercase(Locale.ROOT)}",
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.Scroll -> ExtractedEntities(
            intentName = "Scroll",
            action = "scroll_${command.direction.name.lowercase(Locale.ROOT)}",
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.TapTarget -> ExtractedEntities(
            intentName = "TapTarget",
            action = "tap",
            parameters = mapOf("target" to command.targetText),
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.TypeText -> ExtractedEntities(
            intentName = "TypeText",
            action = "type_text",
            messageContent = command.text,
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.Volume -> ExtractedEntities(
            intentName = "Volume",
            action = "volume_${command.action.name.lowercase(Locale.ROOT)}",
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.Torch -> ExtractedEntities(
            intentName = "Torch",
            action = when (command.enabled) {
                true -> "torch_on"
                false -> "torch_off"
                null -> "torch_toggle"
            },
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.OpenSettings -> ExtractedEntities(
            intentName = "OpenSettings",
            action = "open_settings_${command.section.name.lowercase(Locale.ROOT)}",
            application = "Settings",
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.SelectOption -> ExtractedEntities(
            intentName = "SelectOption",
            action = "select_option",
            parameters = mapOf("index" to command.index.toString()),
            previousContext = previousContext,
            source = source
        )
        VoiceCommand.ConfirmAction -> ExtractedEntities(
            intentName = "ConfirmAction",
            action = "confirm",
            previousContext = previousContext,
            source = source
        )
        VoiceCommand.CancelAction -> ExtractedEntities(
            intentName = "CancelAction",
            action = "cancel",
            previousContext = previousContext,
            source = source
        )
        VoiceCommand.StopListening -> ExtractedEntities(
            intentName = "StopListening",
            action = "stop_listening",
            previousContext = previousContext,
            source = source
        )
        VoiceCommand.Help -> ExtractedEntities(
            intentName = "Help",
            action = "capabilities_help",
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.LearnAlias -> ExtractedEntities(
            intentName = "LearnAlias",
            action = "learn_alias",
            parameters = mapOf(
                "phrase" to command.phrase,
                "target" to command.target.name
            ),
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.Unknown -> ExtractedEntities(
            intentName = "Unknown",
            action = "unknown",
            previousContext = previousContext,
            source = source
        )
    }

    private fun parseSelectionOption(
        norm: String,
        options: List<ContactEntry>
    ): VoiceCommand.SelectOption? {
        val numberMap = mapOf(
            "1" to 0, "one" to 0, "first" to 0, "ek" to 0, "pehla" to 0, "pehle" to 0, "pehle wala" to 0, "first one" to 0, "पहला" to 0,
            "2" to 1, "two" to 1, "second" to 1, "do" to 1, "dusra" to 1, "doosra" to 1, "dusra wala" to 1, "second one" to 1, "दूसरा" to 1,
            "3" to 2, "three" to 2, "third" to 2, "teen" to 2, "teesra" to 2, "tisra" to 2, "तीसरा" to 2,
            "4" to 3, "four" to 3, "fourth" to 3, "char" to 3, "chautha" to 3, "चौथा" to 3
        )
        numberMap[norm]?.let { idx ->
            if (idx in options.indices) return VoiceCommand.SelectOption(idx, options[idx].displayName)
        }
        Regex("""(?:number|option|wala)?\s*([1-4])\b""").find(norm)?.let { m ->
            val idx = m.groupValues[1].toInt() - 1
            if (idx in options.indices) return VoiceCommand.SelectOption(idx, options[idx].displayName)
        }
        options.forEachIndexed { idx, entry ->
            val lowerName = entry.displayName.lowercase(Locale.ROOT)
            if (norm == lowerName || lowerName.contains(norm) && norm.length >= 3) {
                return VoiceCommand.SelectOption(idx, entry.displayName)
            }
        }
        return null
    }

    private fun isCapabilitiesQuestion(norm: String): Boolean {
        return norm.contains("kya kar sakte") ||
            norm.contains("kya kya kar sakte") ||
            norm.contains("what can you do") ||
            norm.contains("how can you help") ||
            norm.contains("tumhara kaam") ||
            norm.contains("features batao") ||
            norm.contains("क्या कर सकते")
    }

    private fun isBatteryQuery(norm: String): Boolean {
        val hasBattery = norm.contains("battery") || norm.contains("charge") || norm.contains("बैटरी")
        if (!hasBattery) return false
        return norm.contains("kitni") || norm.contains("kitna") || norm.contains("percent") ||
            norm.contains("level") || norm.contains("status") || norm.contains("bachi") ||
            norm.contains("batao") || norm.contains("check") || norm.contains("left") ||
            norm.contains("how much") || norm.contains("कितनी") || norm == "battery"
    }

    private fun isOpenContactsQuery(norm: String): Boolean {
        val hasContacts = norm.contains("contacts") || norm.contains("phonebook") || norm.contains("कॉन्टैक्ट")
        if (!hasContacts) return false
        return norm.contains("open") || norm.contains("kholo") || norm.contains("dikhao") ||
            norm.contains("show") || norm.contains("खोलो") || norm == "contacts"
    }

    private fun parseSearchInApp(raw: String, norm: String): VoiceCommand.SearchInApp? {
        val hasSearch = norm.contains("search") || norm.contains("dhundo") || norm.contains("dhundho") ||
            norm.contains("find") || norm.contains("खोजो") || norm.contains("सर्च")
        if (!hasSearch) return null

        // "YouTube pe lofi music search karo" / "Amazon par shoes dhundo"
        Regex(
            """^(.+?)\s+(?:pe|par|me|mein|on|in|पर|में)\s+(.+?)\s+(?:search|dhundo|dhundho|find|सर्च|खोजो)(?:\s+(?:karo|kar|करो))?$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { m ->
            val app = m.groupValues[1].trim()
            val q = m.groupValues[2].trim()
            if (q.isNotEmpty()) return VoiceCommand.SearchInApp(app, q)
        }

        // "Search shoes on Amazon" / "Search inside YouTube for lofi music"
        Regex(
            """^(?:search|find)\s+(?:inside|in|on)?\s*(.+?)\s+(?:for)\s+(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { m ->
            return VoiceCommand.SearchInApp(m.groupValues[1].trim(), m.groupValues[2].trim())
        }

        Regex(
            """^(?:search|find)\s+(.+?)\s+(?:on|in|inside)\s+(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { m ->
            return VoiceCommand.SearchInApp(m.groupValues[2].trim(), m.groupValues[1].trim())
        }

        // "Search for lofi music" / "lofi music search karo"
        Regex("""^(?:search|find)(?:\s+for)?\s+(.+)$""", RegexOption.IGNORE_CASE).find(raw)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.isNotEmpty() && !q.equals("bar", ignoreCase = true)) {
                return VoiceCommand.SearchInApp(null, q)
            }
        }
        Regex("""^(.+?)\s+(?:search|dhundo|dhundho|सर्च)(?:\s+karo|\s+करो)?$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { m ->
                val q = m.groupValues[1].trim()
                if (q.isNotEmpty()) return VoiceCommand.SearchInApp(null, q)
            }

        return null
    }

    private fun parseCloseApp(norm: String): VoiceCommand.CloseApp? {
        Regex("""^(?:close|exit|quit)\s+(?:the\s+|this\s+)?(.+?)(?:\s+app)?$""").find(norm)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target in setOf("app", "this", "it", "current")) return VoiceCommand.CloseApp(null)
            if (target.isNotEmpty() && target !in setOf("torch", "flashlight")) {
                return VoiceCommand.CloseApp(target)
            }
        }
        Regex("""^(.+?)\s+(?:app\s+)?(?:band\s+karo|close\s+karo|band\s+kar\s+do|बंद\s+करो)$""").find(norm)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target in setOf("app", "ye", "yeh", "is", "ise", "current")) {
                return VoiceCommand.CloseApp(null)
            }
            if (target.isNotEmpty() && !target.contains("torch") && !target.contains("flash") && !target.contains("awaz")) {
                return VoiceCommand.CloseApp(target)
            }
        }
        return null
    }

    private fun parseFlexibleWhatsApp(
        raw: String,
        norm: String,
        lastContactName: String?
    ): VoiceCommand.SendWhatsAppMessage? {
        val hasWhatsApp = norm.contains("whatsapp") || norm.contains("व्हाट्सएप")
        val hasMsgWord = norm.contains("message") || norm.contains("msg") ||
            norm.contains("text") || norm.contains("bhej") || norm.contains("मैसेज") || norm.contains("संदेश")
        val hasSendVerb = norm.contains("bhej") || norm.contains("send") ||
            norm.contains("karo") || norm.contains("kar do") || norm.contains("kardo") ||
            norm.contains("karna") || norm.contains("bol do") || norm.contains("keh do") ||
            norm.contains("text") || norm.contains("भेज") || norm.contains("करो")

        if (!hasWhatsApp && !(hasMsgWord && hasSendVerb)) return null
        // Exclude pure "open whatsapp" / "whatsapp kholo"
        if (norm in setOf("open whatsapp", "whatsapp kholo", "whatsapp open", "whatsapp")) return null

        // Extract body after "saying" / "that" / "likho" / "bol do" / "keh do" / "ki" / ":"
        var workingRaw = raw
        var extractedBody: String? = null
        val bodySplitters = listOf(
            Regex("""\s*:\s*(.+)$"""),
            Regex(
                """\s+(?:saying|that|with\s+message|with\s+text|likh\s+ke\s+bhejo|likh\s+kar\s+bhejo|likho|bol\s+do|keh\s+do|ki|कि)\s+(.+)$""",
                RegexOption.IGNORE_CASE
            )
        )
        for (splitter in bodySplitters) {
            splitter.find(workingRaw)?.let { m ->
                val candidateBody = m.groupValues[1].trim().trimEnd('.', '।')
                if (candidateBody.isNotEmpty() && candidateBody.lowercase(Locale.ROOT) !in placeholderBodies) {
                    extractedBody = candidateBody
                }
                workingRaw = workingRaw.substring(0, m.range.first).trim()
            }
        }

        // Remove platform wrappers like "WhatsApp par", "on WhatsApp", "WhatsApp pe"
        val cleanedForRecipient = workingRaw
            .replace(Regex("""\b(?:on|via|through|using)?\s*whatsapp\s*(?:par|pe|mein|me|message|msg)?\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""व्हाट्सएप\s*(?:पर|में|पे)?"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        var contact: String? = null

        // Strip leading verb/filler phrases before checking "<recipient> ko" so "Message bhejo Suraj ko" works
        val verbPrefixStripped = cleanedForRecipient
            .replace(
                Regex(
                    """^(?:please\s+|kindly\s+)?(?:send\s+(?:a\s+)?(?:message|msg|text)?\s*(?:to\s+)?|message\s+(?:bhejo|bhej\s+do|send\s+karo|karo|kar\s+do)?\s*|text\s+(?:bhejo|karo|kar\s+do)?\s*|bhejo\s+|karo\s+|kar\s+do\s+)""",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .trim()

        // Hindi/Hinglish pattern: "<recipient> ko ..."
        Regex("""^(?:mere\s+|meri\s+|mera\s+|my\s+)?(.+?)\s+(?:ko|को)(?:\s+(.*))?$""", RegexOption.IGNORE_CASE)
            .find(verbPrefixStripped)?.let { m ->
                val cand = m.groupValues[1].trim()
                if (cand.isNotEmpty() && cand.lowercase(Locale.ROOT) !in setOf("message", "msg", "text", "bhejo", "karo")) {
                    contact = cand
                }
                // Check inline trailing body after "bhejo <body...>" (e.g. "WhatsApp par Suraj ko bhejo hello")
                val afterKo = m.groupValues.getOrNull(2)?.trim().orEmpty()
                if (extractedBody.isNullOrBlank() && afterKo.isNotEmpty()) {
                    val afterVerb = afterKo.replace(
                        Regex(
                            """^(?:pe\s+|par\s+|me\s+|mein\s+)?(?:(?:message|msg|text|kuch|something)\s+)?(?:bhejo|bhej\s+do|bhej\s+dena|send\s+karo|send|karo|kar\s+do|kardo|bhejna\s+hai)\s*""",
                            RegexOption.IGNORE_CASE
                        ),
                        ""
                    ).trim().trimEnd('.', '।')
                    if (afterVerb.isNotEmpty() && afterVerb.lowercase(Locale.ROOT) !in placeholderBodies) {
                        extractedBody = afterVerb
                    }
                }
            }

        // English pattern: "... to <recipient>"
        if (contact.isNullOrBlank()) {
            Regex("""\b(?:to|for)\s+(?:my\s+)?(.+?)(?:\s+(?:on\s+whatsapp|via\s+whatsapp|saying|that))?$""", RegexOption.IGNORE_CASE)
                .find(cleanedForRecipient)?.let { m ->
                    contact = m.groupValues[1].trim()
                }
        }

        // Direct "<verb> <recipient>" e.g., "text Suraj bhai"
        if (contact.isNullOrBlank()) {
            Regex("""^(?:text|message|msg|ping)\s+(?:my\s+)?(.+?)$""", RegexOption.IGNORE_CASE)
                .find(cleanedForRecipient)?.let { m ->
                    val cand = m.groupValues[1]
                        .replace(Regex("""\b(karo|kar\s+do|kardo|karna\s+hai|bhejo|bhej\s+do|bhejna\s+hai|send|please)\b""", RegexOption.IGNORE_CASE), "")
                        .trim()
                    if (cand.isNotEmpty() && cand.lowercase(Locale.ROOT) !in placeholderBodies) {
                        contact = cand
                    }
                }
        }

        val resolvedContact = contact
            ?.replace(Regex("""^(?:my|mere|meri|mera)\s+""", RegexOption.IGNORE_CASE), "")
            ?.replace(Regex("""^(?:dost|friend|mitr|yaar)\s+""", RegexOption.IGNORE_CASE), "")
            ?.replace(Regex("""[\p{Punct}।]+$"""), "")
            ?.trim()
            ?.let { if (it.lowercase(Locale.ROOT) in recipientPronouns && !lastContactName.isNullOrBlank()) lastContactName else it }
            .orEmpty()

        return VoiceCommand.SendWhatsAppMessage(
            contactQuery = resolvedContact,
            messageText = extractedBody
        )
    }

    private fun parseFlexibleCall(norm: String, lastContactName: String?): VoiceCommand.CallContact? {
        val hasCall = norm.contains("call") || norm.contains("phone") || norm.contains("dial") ||
            norm.contains("कॉल") || norm.contains("फोन") || norm.contains("फ़ोन")
        val hasVerb = norm.contains("karo") || norm.contains("lagao") || norm.contains("laga") ||
            norm.contains("mila") || norm.contains("call") || norm.contains("dial") ||
            norm.contains("karna") || norm.contains("करो") || norm.contains("लगाओ") || norm.contains("करना")
        if (!hasCall || !hasVerb) return null
        if (norm.contains("silent") || norm.contains("mute") || norm.contains("battery") || norm.contains("setting")) {
            return null
        }

        val strippedPrefix = norm.replace(
            Regex("""^(?:please\s+)?(?:call\s+karo|call\s+karna\s+hai|phone\s+lagao|phone\s+lagana\s+hai|call|phone|dial)\s+"""),
            ""
        ).trim()

        var contact = ""
        Regex("""^(?:mere\s+|meri\s+|my\s+)?(.+?)\s+(?:ko|को)(?:\s|$)""").find(strippedPrefix)?.let { m ->
            contact = m.groupValues[1].trim()
        }
        if (contact.isEmpty()) {
            Regex("""^(?:mere\s+|meri\s+|my\s+)?(.+?)\s+(?:ko|को)\s+(?:call|phone|कॉल|फोन)""").find(norm)?.let { m ->
                contact = m.groupValues[1].trim()
            }
        }
        if (contact.isEmpty()) {
            Regex("""\b(?:call|dial|phone)\s+(?:karo\s+|karna\s+hai\s+|lagao\s+|lagana\s+hai\s+|to\s+)?(?:my\s+)?(.+?)(?:\s+(?:ko|please))?$""")
                .find(norm)?.let { m ->
                    val cand = m.groupValues[1].trim()
                    if (cand !in setOf("karo", "lagao", "karna hai", "lagana hai", "laga do", "lagana")) {
                        contact = cand
                    }
                }
        }

        contact = contact
            .replace(Regex("""^(?:my|mere|meri|mera)\s+"""), "")
            .replace(Regex("""^(?:dost|friend|mitr|yaar)\s+"""), "")
            .trim()
        if (contact in recipientPronouns && !lastContactName.isNullOrBlank()) {
            contact = lastContactName
        }

        return VoiceCommand.CallContact(contact)
    }

    private fun parseVoiceLearnAlias(raw: String, norm: String): VoiceCommand.LearnAlias? {
        val patterns = listOf(
            Regex("""^(?:jab\s+main\s+bolun|jab\s+bolun|seekho)\s+['"]?(.+?)['"]?\s+(?:to|toh|matlab|means)\s+(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:learn\s+(?:command|alias)|teach)\s+['"]?(.+?)['"]?\s+(?:means|to|as|=)\s+(.+)$""", RegexOption.IGNORE_CASE)
        )
        for (pattern in patterns) {
            pattern.find(raw)?.let { m ->
                val phrase = m.groupValues[1].trim().trim('"', '\'')
                val actionRaw = m.groupValues[2].trim()
                if (phrase.isNotEmpty() && actionRaw.isNotEmpty()) {
                    val parsedTarget = VoiceCommandParser.parse(TextNormalizer.correctPhonetics(actionRaw))
                    val mapped = mapSafeAliasTarget(parsedTarget)
                    if (mapped != null) {
                        return VoiceCommand.LearnAlias(phrase, mapped.first, mapped.second)
                    }
                }
            }
        }
        return null
    }

    private fun mapSafeAliasTarget(command: VoiceCommand): Pair<SafeAliasTarget, String?>? = when (command) {
        is VoiceCommand.OpenApp -> SafeAliasTarget.OPEN_APP to command.appQuery
        is VoiceCommand.Navigate -> when (command.target) {
            NavigationTarget.BACK -> SafeAliasTarget.NAVIGATE_BACK to null
            NavigationTarget.HOME -> SafeAliasTarget.NAVIGATE_HOME to null
            else -> null
        }
        is VoiceCommand.Scroll -> when (command.direction) {
            ScrollDirection.DOWN -> SafeAliasTarget.SCROLL_DOWN to null
            ScrollDirection.UP -> SafeAliasTarget.SCROLL_UP to null
            else -> null
        }
        is VoiceCommand.Torch -> when (command.enabled) {
            true -> SafeAliasTarget.TORCH_ON to null
            false -> SafeAliasTarget.TORCH_OFF to null
            null -> null
        }
        is VoiceCommand.Volume -> when (command.action) {
            VolumeAction.UP -> SafeAliasTarget.VOLUME_UP to null
            VolumeAction.DOWN -> SafeAliasTarget.VOLUME_DOWN to null
            VolumeAction.MUTE -> SafeAliasTarget.VOLUME_MUTE to null
            else -> null
        }
        is VoiceCommand.OpenSettings -> if (command.section == SettingsSection.WIFI) {
            SafeAliasTarget.OPEN_WIFI_SETTINGS to null
        } else null
        VoiceCommand.GetBatteryStatus -> SafeAliasTarget.GET_BATTERY to null
        is VoiceCommand.GetWeather -> SafeAliasTarget.GET_WEATHER to command.cityQuery
        VoiceCommand.GetTime -> SafeAliasTarget.GET_TIME to null
        VoiceCommand.OpenContacts -> SafeAliasTarget.OPEN_CONTACTS to null
        else -> null
    }

    private fun parseFlexibleMisc(norm: String): VoiceCommand? {
        if ((norm.contains("phone") || norm.contains("mobile")) &&
            (norm.contains("silent") || norm.contains("mute"))
        ) {
            return VoiceCommand.Volume(VolumeAction.MUTE)
        }
        // Casual "can you open <app>" / "<app> chala do" / "<app> khol do"
        Regex("""^(?:can\s+you\s+|could\s+you\s+)?(?:please\s+)?(?:open|launch|start)\s+(.+?)(?:\s+for\s+me)?$""")
            .find(norm)?.let { m ->
                val app = m.groupValues[1].trim()
                if (app.isNotEmpty()) return VoiceCommand.OpenApp(app)
            }
        Regex("""^(.+?)\s+(?:khol\s+do|kholdo|chala\s+do|chalado|open\s+kar\s+do)$""").find(norm)?.let { m ->
            val app = m.groupValues[1].trim()
            if (app.isNotEmpty()) return VoiceCommand.OpenApp(app)
        }

        // Casual navigation
        if (norm.contains("piche jao") || norm.contains("go back") || norm.contains("ek step back")) {
            return VoiceCommand.Navigate(NavigationTarget.BACK)
        }
        if (norm.contains("home screen pe jao") || norm.contains("main screen pe jao")) {
            return VoiceCommand.Navigate(NavigationTarget.HOME)
        }

        // Casual volume
        if (norm.contains("awaz") || norm.contains("volume")) {
            if (norm.contains("thoda") && (norm.contains("badha") || norm.contains("tez") || norm.contains("jyada"))) {
                return VoiceCommand.Volume(VolumeAction.UP)
            }
            if (norm.contains("thoda") && (norm.contains("kam") || norm.contains("dheema") || norm.contains("dheemi"))) {
                return VoiceCommand.Volume(VolumeAction.DOWN)
            }
        }

        // Casual torch
        if ((norm.contains("torch") || norm.contains("flashlight")) &&
            (norm.contains("jala") || norm.contains("chala") || norm.contains("on"))
        ) {
            return VoiceCommand.Torch(true)
        }
        if ((norm.contains("torch") || norm.contains("flashlight")) &&
            (norm.contains("bujha") || norm.contains("band") || norm.contains("off"))
        ) {
            return VoiceCommand.Torch(false)
        }

        // Casual scroll
        if (norm.contains("scroll") || norm.contains("neeche") || norm.contains("niche") || norm.contains("upar")) {
            if (norm.contains("neeche") || norm.contains("niche") || norm.contains("down")) {
                return VoiceCommand.Scroll(ScrollDirection.DOWN)
            }
            if (norm.contains("upar") || norm.contains("up")) {
                return VoiceCommand.Scroll(ScrollDirection.UP)
            }
        }

        return null
    }
}
