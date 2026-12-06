package com.voicemobile.controller.domain.parser

import com.voicemobile.controller.domain.model.BrightnessAction
import com.voicemobile.controller.domain.model.CommandAlias
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.ExtractedEntities
import com.voicemobile.controller.domain.model.MediaAction
import com.voicemobile.controller.domain.model.NavigationTarget
import com.voicemobile.controller.domain.model.SafeAliasTarget
import com.voicemobile.controller.domain.model.ScrollDirection
import com.voicemobile.controller.domain.model.SettingsSection
import com.voicemobile.controller.domain.model.TaskCommandAction
import com.voicemobile.controller.domain.model.TaskRepeatRule
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.model.VolumeAction
import java.util.Calendar
import java.util.Locale

data class SemanticParseResult(
    val command: VoiceCommand,
    val entities: ExtractedEntities
)

/**
 * Local Semantic NLU engine that extracts intent and entities across English,
 * Hindi, Hinglish, Romanized Hindi, and casual everyday phrasing, correcting
 * STT mispronunciations, checking learned aliases, and splitting multi-step plans.
 */
object SemanticIntentAnalyzer {

    private val placeholderBodies = setOf(
        "kuch", "something", "anything", "msg", "message", "text", "ek message", "a message",
        "कुछ", "एक मैसेज", "मैसेज"
    )

    private val recipientPronouns = setOf(
        "unhe", "unko", "use", "usko", "usse", "him", "her", "them", "that contact", "same person",
        "उन्हें", "उनको", "उसे", "उसको", "उससे"
    )

    fun analyzeCompound(
        rawInput: String,
        conversationState: ConversationState = ConversationState.Idle,
        lastContactName: String? = null,
        aliases: List<CommandAlias> = emptyList()
    ): List<SemanticParseResult> {
        if (conversationState !is ConversationState.Idle) {
            return listOf(analyze(rawInput, conversationState, lastContactName, aliases))
        }
        val single = analyze(rawInput, conversationState, lastContactName, aliases)
        val wakeStripped = TextNormalizer.stripWakeWord(rawInput)
        // Handle "WhatsApp kholo aur Suraj bhai ko hello bolo" before assuming single-step WhatsApp message
        val compoundAppPrefixRegex = Regex(
            pattern = """^(.+?\s+(?:kholo|open(?:\s+karo)?|chalu\s+karo|chalao|launch(?:\s+karo)?|खोलो))\s+(?:and\s+then|aur\s+phir|aur\s+fir|और\s+फिर|then|phir|aur|and|और)\s+(.+)$""",
            option = RegexOption.IGNORE_CASE
        )
        if (single.command is VoiceCommand.SendWhatsAppMessage) {
            compoundAppPrefixRegex.find(wakeStripped)?.let { match ->
                val firstPart = analyze(match.groupValues[1].trim(), ConversationState.Idle, lastContactName, aliases)
                val secondPart = analyze(match.groupValues[2].trim(), ConversationState.Idle, lastContactName, aliases)
                if (firstPart.command is VoiceCommand.OpenApp &&
                    secondPart.command !is VoiceCommand.Unknown &&
                    secondPart.command !is VoiceCommand.ChatReply &&
                    secondPart.command !is VoiceCommand.WakeOnly
                ) {
                    return listOf(firstPart, secondPart)
                }
            }
        }

        // Never split explicit TypeText / ComposeSMS / ComposeEmail / Voice Learn bodies
        if (single.command is VoiceCommand.TypeText ||
            single.command is VoiceCommand.LearnAlias ||
            single.command is VoiceCommand.ComposeSms ||
            single.command is VoiceCommand.ComposeEmail ||
            (single.command is VoiceCommand.SendWhatsAppMessage && !rawInput.contains("chat khol", ignoreCase = true))
        ) {
            return listOf(single)
        }

        val splitRegex = Regex(
            pattern = """(?:\s*,\s*|\s+(?:and\s+then|aur\s+phir|aur\s+fir|और\s+फिर|then|phir|aur|and|और)\s+)""",
            option = RegexOption.IGNORE_CASE
        )
        val parts = wakeStripped.split(splitRegex)
            .map { it.trim().trimEnd('.', '।') }
            .filter { it.isNotEmpty() }
        if (parts.size < 2) {
            return listOf(single)
        }

        val parsedParts = parts.map { part ->
            analyze(part, ConversationState.Idle, lastContactName, aliases)
        }
        val validCommands = parsedParts.all {
            it.command !is VoiceCommand.Unknown &&
                it.command !is VoiceCommand.ChatReply &&
                it.command !is VoiceCommand.WakeOnly
        }
        return if (validCommands) parsedParts else listOf(single)
    }

    fun analyze(
        rawInput: String,
        conversationState: ConversationState = ConversationState.Idle,
        lastContactName: String? = null,
        aliases: List<CommandAlias> = emptyList()
    ): SemanticParseResult {
        if (TextNormalizer.isPureWakeWord(rawInput)) {
            val cmd = VoiceCommand.WakeOnly
            return SemanticParseResult(
                cmd,
                buildEntities(cmd, conversationState::class.simpleName ?: "Idle", "Wake Word Engine")
            )
        }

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

        // 1a. Voice interruption / repeat commands
        if (isStopSpeakingQuery(norm)) {
            val cmd = VoiceCommand.StopSpeaking
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }
        if (isRepeatResponseQuery(norm)) {
            val cmd = VoiceCommand.RepeatLastResponse
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 1b. Voice Command Learning
        parseVoiceLearnAlias(correctedRaw, norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 1c. Clear conversation memory
        if (isClearMemoryQuery(norm)) {
            val cmd = VoiceCommand.ClearMemory
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 1d. Screen Understanding ("Screen par kya hai?", "What is on my screen?")
        if (isReadScreenQuery(norm)) {
            val cmd = VoiceCommand.ReadScreen
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 1e. Device Info ("Device info batao", "Phone storage kitni hai?")
        if (isDeviceInfoQuery(norm)) {
            val cmd = VoiceCommand.GetDeviceInfo
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 1f. Exact percentage volume ("Volume 30 percent kar do")
        parseVolumeSet(norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 1g. Search inside apps & Internet Search before media/weather keywords
        parseSearchInApp(correctedRaw, norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 1h. Brightness, Media, Notifications, Date, Alarm, Timer, Tasks, Reminders before strict parser
        parseBrightness(norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }
        parseMediaControl(norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }
        parseReadNotifications(norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }
        if (isDateQuery(norm)) {
            val cmd = VoiceCommand.GetDate
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }
        parseManageTask(correctedRaw, norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }
        parseSetAlarm(correctedRaw, norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }
        parseSetTimer(correctedRaw, norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }
        parseSetReminder(correctedRaw, norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 1i. Open specific contact WhatsApp chat ("Amit ka chat kholo", "Open Amit's WhatsApp chat")
        parseOpenWhatsAppChat(correctedRaw, norm, lastContactName)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 1j. SMS & Email composition
        parseComposeSms(correctedRaw, norm, lastContactName)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }
        parseComposeEmail(correctedRaw, norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 2. Preserve direct strict parser for exact/type commands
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

        // 3. Capabilities / Help
        if (isCapabilitiesQuestion(norm)) {
            val cmd = VoiceCommand.Help
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 7. Battery status
        if (isBatteryQuery(norm)) {
            val cmd = VoiceCommand.GetBatteryStatus
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 10. Maps Navigation
        parseNavigateMaps(correctedRaw, norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 11. Open Contacts
        if (isOpenContactsQuery(norm)) {
            val cmd = VoiceCommand.OpenContacts
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 13. Close app
        parseCloseApp(norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 14. Flexible WhatsApp / Messaging Intent (including "<contact> ko bolo <msg>")
        parseFlexibleWhatsApp(correctedRaw, norm, lastContactName)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 15. Flexible Calling Intent
        parseFlexibleCall(norm, lastContactName)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 16. Casual Open App / Navigation / Volume / Torch / Weather / Time
        parseFlexibleMisc(norm)?.let { cmd ->
            return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Local Semantic NLU"))
        }

        // 17. Lightweight offline small talk only when Idle
        if (conversationState is ConversationState.Idle) {
            parseOfflineSmallTalk(norm)?.let { cmd ->
                return SemanticParseResult(cmd, buildEntities(cmd, contextName, "Offline Conversation"))
            }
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
        is VoiceCommand.OpenWhatsAppChat -> ExtractedEntities(
            intentName = "OpenWhatsAppChat",
            action = "open_whatsapp_chat",
            application = "WhatsApp",
            contactName = command.contactQuery.ifBlank { null },
            previousContext = previousContext,
            missingFields = if (command.contactQuery.isBlank()) listOf("contactName") else emptyList(),
            source = source
        )
        is VoiceCommand.ComposeSms -> ExtractedEntities(
            intentName = "ComposeSms",
            action = "compose_sms",
            application = "Messages",
            contactName = command.contactQuery.ifBlank { null },
            messageContent = command.messageText,
            previousContext = previousContext,
            missingFields = if (command.contactQuery.isBlank()) listOf("contactName") else emptyList(),
            source = source
        )
        is VoiceCommand.ComposeEmail -> ExtractedEntities(
            intentName = "ComposeEmail",
            action = "compose_email",
            application = "Email",
            contactName = command.recipientQuery.ifBlank { null },
            messageContent = command.body,
            previousContext = previousContext,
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
        VoiceCommand.GetDeviceInfo -> ExtractedEntities(
            intentName = "GetDeviceInfo",
            action = "get_device_info",
            previousContext = previousContext,
            source = source
        )
        VoiceCommand.GetTime -> ExtractedEntities(
            intentName = "GetTime",
            action = "get_time",
            previousContext = previousContext,
            source = source
        )
        VoiceCommand.GetDate -> ExtractedEntities(
            intentName = "GetDate",
            action = "get_date",
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.SetAlarm -> ExtractedEntities(
            intentName = "SetAlarm",
            action = "set_alarm",
            application = "Clock",
            parameters = mapOf(
                "time" to String.format(Locale.US, "%02d:%02d", command.hour24, command.minute)
            ),
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.SetTimer -> ExtractedEntities(
            intentName = "SetTimer",
            action = "set_timer",
            application = "Clock",
            parameters = mapOf("seconds" to command.durationSeconds.toString()),
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.SetReminder -> ExtractedEntities(
            intentName = "SetReminder",
            action = "set_reminder",
            messageContent = command.title,
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.ManageTask -> ExtractedEntities(
            intentName = "ManageTask",
            action = "task_${command.action.name.lowercase(Locale.ROOT)}",
            messageContent = command.title,
            parameters = mapOf("repeat" to command.repeatRule.name),
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.Brightness -> ExtractedEntities(
            intentName = "Brightness",
            action = "brightness_${command.action.name.lowercase(Locale.ROOT)}",
            parameters = command.levelPercent?.let { mapOf("percent" to it.toString()) } ?: emptyMap(),
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.MediaControl -> ExtractedEntities(
            intentName = "MediaControl",
            action = "media_${command.action.name.lowercase(Locale.ROOT)}",
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.NavigateMaps -> ExtractedEntities(
            intentName = "NavigateMaps",
            action = "navigate_maps",
            application = "Maps",
            searchQuery = command.destination,
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.ReadNotifications -> ExtractedEntities(
            intentName = "ReadNotifications",
            action = "read_notifications",
            application = command.filterApp,
            previousContext = previousContext,
            source = source
        )
        VoiceCommand.ReadScreen -> ExtractedEntities(
            intentName = "ReadScreen",
            action = "read_screen",
            previousContext = previousContext,
            source = source
        )
        VoiceCommand.ClearMemory -> ExtractedEntities(
            intentName = "ClearMemory",
            action = "clear_memory",
            previousContext = previousContext,
            source = source
        )
        VoiceCommand.WakeOnly -> ExtractedEntities(
            intentName = "WakeOnly",
            action = "wake_word",
            previousContext = previousContext,
            source = source
        )
        VoiceCommand.StopSpeaking -> ExtractedEntities(
            intentName = "StopSpeaking",
            action = "stop_speaking",
            previousContext = previousContext,
            source = source
        )
        VoiceCommand.RepeatLastResponse -> ExtractedEntities(
            intentName = "RepeatLastResponse",
            action = "repeat_last_response",
            previousContext = previousContext,
            source = source
        )
        is VoiceCommand.ChatReply -> ExtractedEntities(
            intentName = "ChatReply",
            action = "chat_reply",
            messageContent = command.message,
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
            parameters = command.levelPercent?.let { mapOf("percent" to it.toString()) } ?: emptyMap(),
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
            if (norm == lowerName || (lowerName.contains(norm) && norm.length >= 3)) {
                return VoiceCommand.SelectOption(idx, entry.displayName)
            }
        }
        return null
    }

    private fun isStopSpeakingQuery(norm: String): Boolean {
        return norm in setOf(
            "stop speaking", "be quiet", "shut up", "silence",
            "chup raho", "chup ho jao", "bolna band karo", "awaz band karo",
            "चुप रहो", "बोलना बंद करो", "चुप हो जाओ"
        )
    }

    private fun isRepeatResponseQuery(norm: String): Boolean {
        return norm in setOf(
            "repeat", "repeat that", "say again", "say that again", "repeat last response",
            "fir se bolo", "phir se bolo", "dobara bolo", "dobara batao", "ek baar aur",
            "फिर से बोलो", "दोबारा बोलो", "दोबारा बताओ"
        )
    }

    private fun isClearMemoryQuery(norm: String): Boolean {
        return norm.contains("clear memory") ||
            norm.contains("memory clear") ||
            norm.contains("reset memory") ||
            norm.contains("forget conversation") ||
            norm.contains("purani baatein bhool") ||
            norm.contains("memory saaf") ||
            norm.contains("मेमोरी क्लियर") ||
            norm.contains("मेमोरी साफ")
    }

    private fun isReadScreenQuery(norm: String): Boolean {
        val hasScreen = norm.contains("screen") || norm.contains("स्क्रीन") || norm.contains("buttons") || norm.contains("बटन")
        if (!hasScreen) return false
        return norm.contains("read") || norm.contains("what is on") || norm.contains("what's on") ||
            norm.contains("padho") || norm.contains("pado") || norm.contains("par kya") ||
            norm.contains("pe kya") || norm.contains("dikhao") || norm.contains("batao") ||
            norm.contains("visible") || norm.contains("पढ़ो") || norm.contains("पर क्या") ||
            norm.contains("दिखाओ")
    }

    private fun isDeviceInfoQuery(norm: String): Boolean {
        return norm.contains("device info") || norm.contains("phone info") ||
            norm.contains("phone storage") || norm.contains("storage kitni") ||
            norm.contains("kitni ram") || norm.contains("android version") ||
            norm.contains("डिवाइस जानकारी") || norm.contains("फोन की जानकारी")
    }

    private fun parseVolumeSet(norm: String): VoiceCommand.Volume? {
        if (!norm.contains("volume") && !norm.contains("awaz") && !norm.contains("आवाज") && !norm.contains("वॉल्यूम")) {
            return null
        }
        Regex("""(\d{1,3})\s*(?:%|percent|प्रतिशत)""").find(norm)?.let { m ->
            val pct = m.groupValues[1].toIntOrNull()
            if (pct != null && pct in 0..100) {
                return VoiceCommand.Volume(VolumeAction.SET, pct)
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

    private fun parseReadNotifications(norm: String): VoiceCommand.ReadNotifications? {
        val hasNotifWord = norm.contains("notification") || norm.contains("notifications") ||
            norm.contains("नोटिफिकेशन") || norm.contains("सूचना") || norm.contains("suchna")
        val hasAskVerb = norm.contains("read") || norm.contains("padho") || norm.contains("pado") ||
            norm.contains("sunao") || norm.contains("batao") || norm.contains("dikhao") ||
            norm.contains("check") || norm.contains("summary") || norm.contains("पढ़ो") ||
            norm.contains("बताओ") || norm.contains("सुनाओ") || norm.contains("दिखाओ") ||
            norm.contains("जरूरी") || norm.contains("zaroori") || norm.contains("aaya")
        if (!hasNotifWord || !hasAskVerb) return null

        val filter = when {
            norm.contains("whatsapp") || norm.contains("व्हाट्सएप") -> "WhatsApp"
            else -> null
        }
        return VoiceCommand.ReadNotifications(filter)
    }

    private fun isDateQuery(norm: String): Boolean {
        val hasDateWord = norm.contains("tarikh") || norm.contains("tareekh") ||
            norm.contains("date") || norm.contains("तारीख") || norm.contains("दिनांक") ||
            norm.contains("aaj kaun sa din") || norm.contains("what day is") ||
            norm.contains("aaj kya din")
        if (!hasDateWord) return false
        return norm.contains("kya") || norm.contains("what") || norm.contains("batao") ||
            norm.contains("tell") || norm.contains("today") || norm.contains("aaj") ||
            norm.contains("आज") || norm.contains("क्या") || norm.contains("बताओ") ||
            norm == "date" || norm == "today's date"
    }

    private fun parseManageTask(raw: String, norm: String): VoiceCommand.ManageTask? {
        val hasTask = norm.contains("task") || norm.contains("to do") || norm.contains("todo") || norm.contains("टास्क")
        val isRepeatingReminder = (norm.contains("repeating") || norm.contains("daily") || norm.contains("weekly") || norm.contains("roz") || norm.contains("har roz")) &&
            (norm.contains("reminder") || norm.contains("task") || norm.contains("याद"))
        if (!hasTask && !isRepeatingReminder) return null

        val repeatRule = when {
            norm.contains("daily") || norm.contains("every day") || norm.contains("roz") || norm.contains("har roz") || norm.contains("रोज़") ->
                TaskRepeatRule.DAILY
            norm.contains("weekly") || norm.contains("every week") || norm.contains("har hafte") || norm.contains("साप्ताहिक") ->
                TaskRepeatRule.WEEKLY
            else -> TaskRepeatRule.NONE
        }

        if (norm.contains("list") || norm.contains("dikhao") || norm.contains("batao") || norm.contains("show") || norm.contains("पढ़ो") || norm.contains("दिखाओ")) {
            return VoiceCommand.ManageTask(TaskCommandAction.LIST)
        }

        val cleanedTitle = raw
            .replace(
                Regex(
                    """\b(?:jarvis|please|add\s+(?:a\s+)?task(?:\s+to)?|task\s+add\s+karo|task\s+complete\s+karo|complete\s+task|repeating\s+reminder(?:\s+lagao)?|daily|weekly|every\s+day|every\s+week|ka\s+repeating\s+reminder\s+lagao|ka\s+task\s+(?:add|set)\s+karo|टास्क\s+जोड़ो)\b""",
                    RegexOption.IGNORE_CASE
                ),
                " "
            )
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimEnd('.', '।')

        if (norm.contains("complete") || norm.contains("done") || norm.contains("finish") || norm.contains("पूरा")) {
            return VoiceCommand.ManageTask(TaskCommandAction.COMPLETE, cleanedTitle.ifBlank { null })
        }

        return VoiceCommand.ManageTask(
            action = TaskCommandAction.ADD,
            title = cleanedTitle.ifBlank { "New Task" },
            repeatRule = repeatRule
        )
    }

    private fun parseSetAlarm(raw: String, norm: String): VoiceCommand.SetAlarm? {
        if (!norm.contains("alarm") && !norm.contains("अलार्म")) return null

        val match = Regex("""(\d{1,2})(?::(\d{2})|\s+(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.|baje|बजे)?""")
            .find(norm) ?: return null
        val hourRaw = match.groupValues[1].toIntOrNull() ?: return null
        val minuteRaw = (match.groupValues[2].ifEmpty { match.groupValues[3] }).toIntOrNull() ?: 0
        if (hourRaw !in 0..23 || minuteRaw !in 0..59) return null

        val suffix = match.groupValues[4].lowercase(Locale.ROOT)
        val isPmHint = suffix.startsWith("p") ||
            norm.contains("shaam") || norm.contains("sham") || norm.contains("raat") ||
            norm.contains("rat") || norm.contains("afternoon") || norm.contains("evening") ||
            norm.contains("night") || norm.contains("शाम") || norm.contains("रात")
        val isAmHint = suffix.startsWith("a") ||
            norm.contains("subah") || norm.contains("morning") || norm.contains("सुबह")

        var hour24 = hourRaw
        if (hourRaw in 1..12) {
            if (isPmHint && hourRaw < 12) hour24 = hourRaw + 12
            if (isAmHint && hourRaw == 12) hour24 = 0
        }
        return VoiceCommand.SetAlarm(hour24 = hour24.coerceIn(0, 23), minute = minuteRaw, label = "JARVIS Alarm")
    }

    private fun parseSetTimer(raw: String, norm: String): VoiceCommand.SetTimer? {
        if (!norm.contains("timer") && !norm.contains("टाइमर")) return null
        val m = Regex("""(\d+)\s*(hour|hours|hr|hrs|ghanta|ghante|घंटा|घंटे|minute|minutes|min|mins|मिनट|second|seconds|sec|secs|सेकंड)""")
            .find(norm)
        val value = m?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val unit = m.groupValues[2].lowercase(Locale.ROOT)
        val seconds = when {
            unit.startsWith("h") || unit.startsWith("g") || unit.contains("घंट") -> value * 3600
            unit.startsWith("m") || unit.contains("मिन") -> value * 60
            else -> value
        }.coerceIn(1, 86_400)
        return VoiceCommand.SetTimer(durationSeconds = seconds, label = "JARVIS Timer")
    }

    private fun parseSetReminder(raw: String, norm: String): VoiceCommand.SetReminder? {
        val hasReminder = norm.contains("reminder") || norm.contains("remind") ||
            norm.contains("रिमाइंडर") || norm.contains("याद दिला") || norm.contains("yaad dila")
        if (!hasReminder) return null

        var title = raw
            .replace(Regex("""\b(?:jarvis|please|set\s+(?:a\s+)?reminder(?:\s+for|\s+to)?|remind\s+me(?:\s+to)?|reminder\s+(?:lagao|set\s+karo|rakh\s+do)|ka\s+reminder(?:\s+lagao|\s+set\s+karo)?|रिमाइंडर(?:\s+लगाओ|\s+सेट\s+करो)?)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimEnd('.', '।')

        if (title.isBlank()) title = "Voice Reminder"

        var triggerMillis: Long? = null
        Regex("""(\d+)\s*(minute|minutes|min|मिनट|hour|hours|hr|घंटे)""").find(norm)?.let { m ->
            val n = m.groupValues[1].toLongOrNull() ?: 0L
            if (n > 0) {
                val multiplier = if (m.groupValues[2].startsWith("h") || m.groupValues[2].contains("घंट")) 3_600_000L else 60_000L
                val cal = Calendar.getInstance()
                triggerMillis = cal.timeInMillis + n * multiplier
            }
        }
        return VoiceCommand.SetReminder(title = title, triggerTimeMillis = triggerMillis)
    }

    private fun parseOpenWhatsAppChat(
        raw: String,
        norm: String,
        lastContactName: String?
    ): VoiceCommand.OpenWhatsAppChat? {
        val genericContactPlaceholders = setOf(
            "someone", "anyone", "a contact", "contact", "person", "kisi", "kisi ka",
            "kisi vyakti", "किसी", "किसी व्यक्ति", "किसी कॉन्टैक्ट"
        )
        Regex("""^(?:open\s+)?(.+?)(?:'s|s)?\s+(?:ka|ki|ke|के|का|की)?\s*(?:(?:whatsapp|व्हाट्सएप)\s+)?(?:chat|चैट)\s+(?:kholo|open(?:\s+karo)?|dikhao|खोलो|ओपन\s+करो|दिखाओ)$""", RegexOption.IGNORE_CASE)
            .find(raw.trim().trimEnd('.', '।'))?.let { m ->
                var cand = m.groupValues[1]
                    .replace(Regex("""^(?:whatsapp|व्हाट्सएप)\s+(?:par|pe|mein|me|on|पर|पे|में)\s*""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("""\b(?:on\s+whatsapp|whatsapp)\b""", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (cand.lowercase(Locale.ROOT) in genericContactPlaceholders) {
                    return VoiceCommand.OpenWhatsAppChat("")
                }
                if (cand.lowercase(Locale.ROOT) in recipientPronouns && !lastContactName.isNullOrBlank()) {
                    cand = lastContactName
                }
                if (cand.isNotBlank()) return VoiceCommand.OpenWhatsAppChat(cand)
            }
        Regex("""^(?:open|kholo|खोलो)\s+(?:whatsapp\s+|व्हाट्सएप\s+)?(?:chat|चैट)\s+(?:of|for|with|की|का)?\s*(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw.trim().trimEnd('.', '।'))?.let { m ->
                var cand = m.groupValues[1].trim()
                if (cand.lowercase(Locale.ROOT) in genericContactPlaceholders) {
                    return VoiceCommand.OpenWhatsAppChat("")
                }
                if (cand.lowercase(Locale.ROOT) in recipientPronouns && !lastContactName.isNullOrBlank()) {
                    cand = lastContactName
                }
                if (cand.isNotBlank()) return VoiceCommand.OpenWhatsAppChat(cand)
            }
        return null
    }

    private fun parseComposeSms(
        raw: String,
        norm: String,
        lastContactName: String?
    ): VoiceCommand.ComposeSms? {
        if (!norm.contains("sms")) return null

        var working = raw.trim().trimEnd('.', '।')
        var body: String? = null
        listOf(
            Regex("""\s*:\s*(.+)$"""),
            Regex("""\s+(?:saying|that|likho|bolo|ki|कि)\s+(.+)$""", RegexOption.IGNORE_CASE)
        ).forEach { sp ->
            sp.find(working)?.let { m ->
                body = m.groupValues[1].trim()
                working = working.substring(0, m.range.first).trim()
            }
        }

        val cleaned = working
            .replace(Regex("""\b(?:send|compose|write|ek)?\s*sms\s*(?:bhejo|send\s+karo|karo|to|for)?\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        var contact = ""
        Regex("""^(.+?)\s+(?:ko|को)(?:\s+(.*))?$""", RegexOption.IGNORE_CASE).find(cleaned)?.let { m ->
            contact = m.groupValues[1].trim()
            val afterKo = m.groupValues.getOrNull(2)?.trim().orEmpty()
            if (body.isNullOrBlank() && afterKo.isNotBlank()) {
                val stripped = afterKo.replace(Regex("""\b(?:bhejo|send|karo|kar\s+do|भेजो)\b""", RegexOption.IGNORE_CASE), "").trim()
                if (stripped.isNotEmpty()) body = stripped
            }
        }
        if (contact.isBlank()) {
            contact = cleaned.replace(Regex("""^(?:to|for)\s+""", RegexOption.IGNORE_CASE), "").trim()
        }
        if (contact.lowercase(Locale.ROOT) in recipientPronouns && !lastContactName.isNullOrBlank()) {
            contact = lastContactName
        }
        return VoiceCommand.ComposeSms(contact, body)
    }

    private fun parseComposeEmail(raw: String, norm: String): VoiceCommand.ComposeEmail? {
        if (!norm.contains("email") && !norm.contains("e-mail") && !norm.contains("mail") && !norm.contains("ईमेल")) {
            return null
        }
        if (norm.contains("gmail open") || norm == "open email" || norm == "open gmail") return null

        var working = raw.trim().trimEnd('.', '।')
        var body: String? = null
        listOf(
            Regex("""\s*:\s*(.+)$"""),
            Regex("""\s+(?:saying|that|about|regarding|subject|likho|ki|कि)\s+(.+)$""", RegexOption.IGNORE_CASE)
        ).forEach { sp ->
            sp.find(working)?.let { m ->
                body = m.groupValues[1].trim()
                working = working.substring(0, m.range.first).trim()
            }
        }

        val cleaned = working
            .replace(Regex("""\b(?:send|compose|draft|write|ek)?\s*(?:an?\s+)?(?:email|e-mail|mail|ईमेल)\s*(?:draft|likho|bhejo|karo|to|for)?\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        var recipient = ""
        Regex("""^(.+?)\s+(?:ko|को)(?:\s+.*)?$""", RegexOption.IGNORE_CASE).find(cleaned)?.let { m ->
            recipient = m.groupValues[1].trim()
        }
        if (recipient.isBlank()) {
            recipient = cleaned.replace(Regex("""^(?:to|for)\s+""", RegexOption.IGNORE_CASE), "").trim()
        }
        return VoiceCommand.ComposeEmail(
            recipientQuery = recipient,
            subject = body?.take(48),
            body = body
        )
    }

    private fun isBatteryQuery(norm: String): Boolean {
        val hasBattery = norm.contains("battery") || norm.contains("charge") || norm.contains("बैटरी")
        if (!hasBattery) return false
        return norm.contains("kitni") || norm.contains("kitna") || norm.contains("percent") ||
            norm.contains("level") || norm.contains("status") || norm.contains("bachi") ||
            norm.contains("batao") || norm.contains("check") || norm.contains("left") ||
            norm.contains("how much") || norm.contains("कितनी") || norm == "battery"
    }

    private fun parseBrightness(norm: String): VoiceCommand.Brightness? {
        val hasBrightness = norm.contains("brightness") || norm.contains("chamak") ||
            norm.contains("roshni") || norm.contains("चमक") || norm.contains("ब्राइटनेस")
        if (!hasBrightness) return null

        Regex("""(\d{1,3})\s*%?""").find(norm)?.let { m ->
            val pct = m.groupValues[1].toIntOrNull()
            if (pct != null && pct in 0..100) {
                return VoiceCommand.Brightness(BrightnessAction.SET, pct)
            }
        }
        return when {
            norm.contains("auto") || norm.contains("ऑटो") ->
                VoiceCommand.Brightness(BrightnessAction.AUTO)
            norm.contains("full") || norm.contains("max") || norm.contains("100") ->
                VoiceCommand.Brightness(BrightnessAction.SET, 100)
            norm.contains("min") || norm.contains("zero") ->
                VoiceCommand.Brightness(BrightnessAction.SET, 10)
            norm.contains("up") || norm.contains("increase") || norm.contains("badha") ||
                norm.contains("zyada") || norm.contains("jyada") || norm.contains("tez") ||
                norm.contains("बढ़ा") || norm.contains("ज्यादा") ->
                VoiceCommand.Brightness(BrightnessAction.UP)
            norm.contains("down") || norm.contains("decrease") || norm.contains("kam") ||
                norm.contains("low") || norm.contains("कम") || norm.contains("घटा") ->
                VoiceCommand.Brightness(BrightnessAction.DOWN)
            else -> null
        }
    }

    private fun parseMediaControl(norm: String): VoiceCommand.MediaControl? {
        val hasMedia = norm.contains("music") || norm.contains("song") || norm.contains("gaana") ||
            norm.contains("gana") || norm.contains("audio") || norm.contains("gaane") ||
            norm.contains("म्यूजिक") || norm.contains("गाना") || norm.contains("संगीत")
        if (!hasMedia) {
            if (norm in setOf("next track", "previous track", "pause playback", "resume music")) {
                return when {
                    norm.contains("next") -> VoiceCommand.MediaControl(MediaAction.NEXT)
                    norm.contains("prev") -> VoiceCommand.MediaControl(MediaAction.PREVIOUS)
                    norm.contains("pause") -> VoiceCommand.MediaControl(MediaAction.PAUSE)
                    else -> VoiceCommand.MediaControl(MediaAction.PLAY)
                }
            }
            return null
        }
        return when {
            norm.contains("next") || norm.contains("agla") || norm.contains("अगला") ->
                VoiceCommand.MediaControl(MediaAction.NEXT)
            norm.contains("prev") || norm.contains("pichla") || norm.contains("पिछला") ->
                VoiceCommand.MediaControl(MediaAction.PREVIOUS)
            norm.contains("play pause") || norm.contains("toggle") ->
                VoiceCommand.MediaControl(MediaAction.PLAY_PAUSE)
            norm.contains("pause") || norm.contains("roko") || norm.contains("rok") || norm.contains("रोको") ->
                VoiceCommand.MediaControl(MediaAction.PAUSE)
            norm.contains("stop") || norm.contains("band") || norm.contains("बंद") ->
                VoiceCommand.MediaControl(MediaAction.STOP)
            norm.contains("play") || norm.contains("chala") || norm.contains("resume") ||
                norm.contains("baja") || norm.contains("चला") || norm.contains("बजा") ->
                VoiceCommand.MediaControl(MediaAction.PLAY)
            else -> null
        }
    }

    private fun parseNavigateMaps(raw: String, norm: String): VoiceCommand.NavigateMaps? {
        val hasNav = norm.contains("navigate") || norm.contains("directions") ||
            norm.contains("rasta") || norm.contains("route") || norm.contains("google maps") ||
            norm.contains("रास्ता") || norm.contains("नेविगेट") || norm.contains("नेविगेशन")
        if (!hasNav) return null

        val patterns = listOf(
            Regex("""^(?:navigate|directions|route)\s+(?:to|for)?\s*(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(.+?)\s+(?:ka|ke|ki|का|के)\s+(?:rasta|रास्ता|route|navigation|directions)\s*(?:dikhao|batao|chalu\s+karo|दिखाओ|बताओ)?$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:google\s+maps?\s+(?:pe|par|on)?\s*)(.+?)\s+(?:le\s+chalo|navigate|dikhao|search\s+karo)?$""", RegexOption.IGNORE_CASE)
        )
        for (p in patterns) {
            p.find(raw)?.let { m ->
                val dest = m.groupValues[1]
                    .replace(Regex("""\b(?:google\s+maps|maps|par|pe|dikhao|batao|rasta|navigation|chalu|karo)\b""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .trimEnd('.', '।')
                if (dest.isNotBlank()) return VoiceCommand.NavigateMaps(dest)
            }
        }
        return null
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

        Regex(
            """^(.+?)\s+(?:pe|par|me|mein|on|in|पर|में)\s+(.+?)\s+(?:search|dhundo|dhundho|find|सर्च|खोजो)(?:\s+(?:karo|kar|करो))?$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { m ->
            val app = m.groupValues[1].trim()
            val q = m.groupValues[2].trim()
            if (q.isNotEmpty()) return VoiceCommand.SearchInApp(app, q)
        }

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
        // Explicit "<pronoun> bolo <message>" e.g. "Usko bolo main baad mein baat karunga"
        Regex("""^(usko|usse|unko|unhe|use|उसको|उससे|उनको|उन्हें|उसे)\s+(?:bolo|bol\s+do|keh\s+do|बोलो|कह\s+दो)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw.trim().trimEnd('.', '।'))?.let { m ->
                val body = m.groupValues[2].trim()
                if (!lastContactName.isNullOrBlank() && body.isNotBlank() && body.lowercase(Locale.ROOT) !in placeholderBodies) {
                    return VoiceCommand.SendWhatsAppMessage(lastContactName, body)
                }
            }

        // Explicit "<recipient> ko bolo <message>" / "Papa ko bolo main ghar aa raha hoon"
        Regex("""^(?:mere\s+|meri\s+|mera\s+|my\s+)?(.+?)\s+(?:ko|को)\s+(?:bolo|bol\s+do|keh\s+do|बोलो|कह\s+दो)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw.trim().trimEnd('.', '।'))?.let { m ->
                var cand = m.groupValues[1]
                    .replace(Regex("""^(?:my|mere|meri|mera)\s+""", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (cand.lowercase(Locale.ROOT) in recipientPronouns && !lastContactName.isNullOrBlank()) {
                    cand = lastContactName
                }
                val body = m.groupValues[2].trim()
                if (cand.isNotBlank() && body.isNotBlank() && body.lowercase(Locale.ROOT) !in placeholderBodies) {
                    return VoiceCommand.SendWhatsAppMessage(cand, body)
                }
            }

        // Hindi SOV "<recipient> ko <message> bolo" / "Suraj bhai ko hello bolo"
        Regex("""^(?:mere\s+|meri\s+|mera\s+|my\s+|मेरे\s+)?(.+?)\s+(?:ko|को)\s+(.+?)\s+(?:bolo|bol\s+do|keh\s+do|बोलो|कह\s+दो|बोल\s+दो)$""", RegexOption.IGNORE_CASE)
            .find(raw.trim().trimEnd('.', '।'))?.let { m ->
                var cand = m.groupValues[1]
                    .replace(Regex("""^(?:my|mere|meri|mera|मेरे)\s+""", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (cand.lowercase(Locale.ROOT) in recipientPronouns && !lastContactName.isNullOrBlank()) {
                    cand = lastContactName
                }
                val body = m.groupValues[2]
                    .replace(
                        Regex(
                            """^(?:on\s+|via\s+)?(?:whatsapp|व्हाट्सएप)\s+(?:par|pe|mein|me|पर|पे|में)\s+""",
                            RegexOption.IGNORE_CASE
                        ),
                        ""
                    )
                    .trim()
                val bodyLower = body.lowercase(Locale.ROOT)
                if (cand.isNotBlank() &&
                    body.isNotBlank() &&
                    bodyLower !in placeholderBodies &&
                    !bodyLower.startsWith("whatsapp ")
                ) {
                    return VoiceCommand.SendWhatsAppMessage(cand, body)
                }
            }

        val hasWhatsApp = norm.contains("whatsapp") || norm.contains("व्हाट्सएप")
        val hasMsgWord = norm.contains("message") || norm.contains("msg") ||
            norm.contains("text") || norm.contains("bhej") || norm.contains("मैसेज") ||
            norm.contains("संदेश") || norm.contains("भेज")
        val hasSendVerb = norm.contains("bhej") || norm.contains("send") ||
            norm.contains("karo") || norm.contains("kar do") || norm.contains("kardo") ||
            norm.contains("karna") || norm.contains("bol do") || norm.contains("keh do") ||
            norm.contains("bolo") || norm.contains("text") || norm.contains("भेज") ||
            norm.contains("करो") || norm.contains("करना") || norm.contains("बोल") ||
            norm.contains("कह")

        if (!hasWhatsApp && !(hasMsgWord && hasSendVerb)) return null
        if (norm in setOf("open whatsapp", "whatsapp kholo", "whatsapp open", "whatsapp", "व्हाट्सएप खोलो")) return null

        var workingRaw = raw
        var extractedBody: String? = null
        val bodySplitters = listOf(
            Regex("""\s*:\s*(.+)$"""),
            Regex(
                """\s+(?:saying|that|with\s+message|with\s+text|likh\s+ke\s+bhejo|likh\s+kar\s+bhejo|likho|bol\s+do|keh\s+do|bolo|ki|कि)\s+(.+)$""",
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

        val cleanedForRecipient = workingRaw
            .replace(
                Regex(
                    """(?:\bon\s+|\bvia\s+|\bthrough\s+|\busing\s+)?(?:whatsapp|व्हाट्सएप)(?:\s+(?:khol\s*kar|kholkar|khol\s*ke|open\s+kar\s*ke|par|pe|mein|me|message|msg|खोलकर|खोल\s*कर|पर|में|पे))*""",
                    RegexOption.IGNORE_CASE
                ),
                " "
            )
            .replace(Regex("""(?:खोलकर|kholkar)\s*"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        var contact: String? = null

        val verbPrefixStripped = cleanedForRecipient
            .replace(
                Regex(
                    """^(?:please\s+|kindly\s+)?(?:send\s+(?:a\s+)?(?:message|msg|text)?\s*(?:to\s+)?|message\s+(?:bhejo|bhej\s+do|send\s+karo|karo|kar\s+do)?\s*|text\s+(?:bhejo|karo|kar\s+do)?\s*|bhejo\s+|karo\s+|kar\s+do\s+)""",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .trim()

        Regex("""^(?:mere\s+|meri\s+|mera\s+|my\s+|मेरे\s+)?(.+?)\s+(?:ko|को)(?:\s+(.*))?$""", RegexOption.IGNORE_CASE)
            .find(verbPrefixStripped)?.let { m ->
                val cand = m.groupValues[1].trim()
                if (cand.isNotEmpty() && cand.lowercase(Locale.ROOT) !in setOf("message", "msg", "text", "bhejo", "karo", "मैसेज", "भेजो")) {
                    contact = cand
                }
                val afterKo = m.groupValues.getOrNull(2)?.trim().orEmpty()
                if (extractedBody.isNullOrBlank() && afterKo.isNotEmpty()) {
                    val verbStripRegex = Regex(
                        """^(?:pe\s+|par\s+|me\s+|mein\s+|पे\s+|पर\s+|में\s+|एक\s+)?(?:(?:message|msg|text|kuch|something|मैसेज|संदेश|कुछ)\s+)?(?:bhejo|bhej\s+do|bhej\s+dena|bhejna\s+hai|send\s+karo|send|karo|kar\s+do|kardo|karna\s+hai|भेजो|भेज\s+दो|करना\s+है)\s*|\s*(?:bhejo|bhej\s+do|bhej\s+dena|send\s+karo|send|karo|kar\s+do|kardo|भेजो|भेज\s+दो|कर\s+दो)$""",
                        RegexOption.IGNORE_CASE
                    )
                    var afterVerb = afterKo.replace(verbStripRegex, "").trim()
                    afterVerb = afterVerb.replace(verbStripRegex, "").trim().trimEnd('.', '।')
                    if (afterVerb.isNotEmpty() && afterVerb.lowercase(Locale.ROOT) !in placeholderBodies) {
                        extractedBody = afterVerb
                    }
                }
            }

        if (contact.isNullOrBlank()) {
            Regex("""\b(?:to|for)\s+(?:my\s+)?(.+?)(?:\s+(?:on\s+whatsapp|via\s+whatsapp|saying|that))?$""", RegexOption.IGNORE_CASE)
                .find(cleanedForRecipient)?.let { m ->
                    contact = m.groupValues[1].trim()
                }
        }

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
            ?.replace(Regex("""^(?:my|mere|meri|mera|मेरे|मेरी)\s+""", RegexOption.IGNORE_CASE), "")
            ?.replace(Regex("""^(?:dost|friend|mitr|yaar|दोस्त)\s+""", RegexOption.IGNORE_CASE), "")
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
        Regex("""^(?:can\s+you\s+|could\s+you\s+)?(?:please\s+)?(?:open|launch|start)\s+(.+?)(?:\s+for\s+me)?$""")
            .find(norm)?.let { m ->
                val app = m.groupValues[1].trim()
                if (app.isNotEmpty()) return VoiceCommand.OpenApp(app)
            }
        Regex("""^(.+?)\s+(?:khol\s+do|kholdo|chala\s+do|chalado|open\s+kar\s+do)$""").find(norm)?.let { m ->
            val app = m.groupValues[1].trim()
            if (app.isNotEmpty()) return VoiceCommand.OpenApp(app)
        }

        if (norm.contains("piche jao") || norm.contains("go back") || norm.contains("ek step back")) {
            return VoiceCommand.Navigate(NavigationTarget.BACK)
        }
        if (norm.contains("home screen pe jao") || norm.contains("main screen pe jao") || norm.contains("home screen par jao")) {
            return VoiceCommand.Navigate(NavigationTarget.HOME)
        }

        if (norm.contains("awaz") || norm.contains("volume")) {
            if (norm.contains("thoda") && (norm.contains("badha") || norm.contains("tez") || norm.contains("jyada"))) {
                return VoiceCommand.Volume(VolumeAction.UP)
            }
            if (norm.contains("thoda") && (norm.contains("kam") || norm.contains("dheema") || norm.contains("dheemi"))) {
                return VoiceCommand.Volume(VolumeAction.DOWN)
            }
        }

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

    private fun parseOfflineSmallTalk(norm: String): VoiceCommand.ChatReply? {
        return when {
            norm in setOf("hi", "hello", "hey", "namaste", "नमस्ते", "good morning", "good evening", "good afternoon") ->
                VoiceCommand.ChatReply("Namaste Sir! Main JARVIS hoon, aapki kya madad kar sakta hoon?")
            norm.contains("how are you") || norm.contains("kaise ho") || norm.contains("kya haal") || norm.contains("कैसे हो") ->
                VoiceCommand.ChatReply("Main bilkul theek hoon Sir! Aapke phone aur voice commands ke liye taiyaar hoon.")
            norm.contains("thank") || norm.contains("shukriya") || norm.contains("dhanyawad") || norm.contains("धन्यवाद") ->
                VoiceCommand.ChatReply("Aapka swagat hai Sir!")
            norm.contains("who are you") || norm.contains("tum kaun ho") || norm.contains("कौन हो") ->
                VoiceCommand.ChatReply("Main JARVIS AI Voice Controller hoon — apps, calls, WhatsApp, notifications aur system settings ke liye aapka personal assistant.")
            else -> null
        }
    }
}
