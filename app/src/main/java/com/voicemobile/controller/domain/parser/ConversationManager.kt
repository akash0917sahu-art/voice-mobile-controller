package com.voicemobile.controller.domain.parser

import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.AssistantGateway
import com.voicemobile.controller.domain.model.CommandAlias
import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.ExtractedEntities
import com.voicemobile.controller.domain.model.JarvisResponses
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.MediaAction
import com.voicemobile.controller.domain.model.PendingActionKind
import com.voicemobile.controller.domain.model.PipelineTrace
import com.voicemobile.controller.domain.model.TaskCommandAction
import com.voicemobile.controller.domain.model.VoiceCommand
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout
import java.util.Locale
import java.util.UUID

/**
 * JARVIS AI Brain & Conversational Engine implementing the 12-stage pipeline:
 * Voice Input -> Speech Recognition -> Language Detection -> Context Analysis ->
 * Intent Detection -> Entity Extraction -> Missing Info Detection -> Action Planning ->
 * Permission Check -> Execution -> Result Verification -> Voice Response.
 */
class ConversationManager(
    private val gateway: AssistantGateway,
    private val aliasStore: CommandAliasStore? = null,
    private val llmClient: IntentLlmClient? = null,
    private val contextTtlMillis: Long = 120_000L,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val taskStore: TaskMemoryStore? = null,
    private val defaultCityProvider: () -> String? = { null },
    private val executionTimeoutMs: Long = 18_000L
) {
    private val _state = MutableStateFlow<ConversationState>(ConversationState.Idle)
    val state: StateFlow<ConversationState> = _state.asStateFlow()

    private val _lastDetectedLanguage = MutableStateFlow(LanguageStyle.HINGLISH)
    val lastDetectedLanguage: StateFlow<LanguageStyle> = _lastDetectedLanguage.asStateFlow()

    private val _lastPipelineTrace = MutableStateFlow<PipelineTrace?>(null)
    val lastPipelineTrace: StateFlow<PipelineTrace?> = _lastPipelineTrace.asStateFlow()

    private var lastContactName: String? = null
    private var lastOpenedApp: String? = null
    private var lastSpokenResponse: String? = null
    private var stateUpdatedAtMillis: Long = 0L
    private var awakeUntilMillis: Long = 0L
    private var unknownCounter = 0

    fun resetConversation() {
        _state.value = ConversationState.Idle
        stateUpdatedAtMillis = clock()
    }

    fun clearMemory() {
        _state.value = ConversationState.Idle
        lastContactName = null
        lastOpenedApp = null
        lastSpokenResponse = null
        stateUpdatedAtMillis = 0L
        awakeUntilMillis = 0L
        unknownCounter = 0
        _lastPipelineTrace.value = null
    }

    private fun updateState(newState: ConversationState) {
        _state.value = newState
        stateUpdatedAtMillis = clock()
    }

    private fun isAwakeWindowActive(): Boolean {
        return clock() <= awakeUntilMillis
    }

    suspend fun handleUtterance(
        rawTranscript: String,
        preferredLanguageOverride: LanguageStyle? = null,
        privilegedMode: PrivilegedBridgeMode = PrivilegedBridgeMode.DISABLED,
        requireWakeWord: Boolean = false,
        fromVoiceInput: Boolean = false,
        onAnnounce: suspend (String, LanguageStyle) -> Unit = { _, _ -> },
        onPermissionRequired: (String) -> Unit = {}
    ): ActionResult {
        val trimmed = rawTranscript.trim()
        val executionId = "JAR-${UUID.randomUUID().toString().take(8).uppercase(Locale.ROOT)}"
        val stages = mutableListOf("Voice Input", "Speech Recognition")

        if (trimmed.isEmpty()) {
            val lang = preferredLanguageOverride ?: _lastDetectedLanguage.value
            val emptyRes = ActionResult(
                success = false,
                message = "No speech detected.",
                spokenFeedback = "",
                detectedLanguage = lang,
                verifiedCompletion = false
            )
            recordTrace(executionId, trimmed, "", lang, ExtractedEntities("Empty", "none"), stages, emptyRes)
            return emptyRes
        }

        // Stage 3: Language Detection
        val detectedLang = preferredLanguageOverride
            ?: LanguageDetector.detect(trimmed, fallback = _lastDetectedLanguage.value)
        _lastDetectedLanguage.value = detectedLang
        stages.add("Language Detection")

        // Stage 4: Context Analysis (expire stale pending dialogs after TTL)
        if (_state.value !is ConversationState.Idle &&
            (clock() - stateUpdatedAtMillis) > contextTtlMillis
        ) {
            updateState(ConversationState.Idle)
        }
        val currentState = _state.value
        val normalized = TextNormalizer.normalizeForNlu(trimmed)
        stages.add("Context Analysis")

        // Stage 4b: Optional Wake Word Gate for hands-free listening
        val wakeWordHeard = TextNormalizer.containsWakeWord(trimmed)
        if (wakeWordHeard) {
            awakeUntilMillis = clock() + 15_000L
        }
        if (requireWakeWord && fromVoiceInput && currentState is ConversationState.Idle &&
            !wakeWordHeard && !isAwakeWindowActive()
        ) {
            val ignoredResult = ActionResult(
                success = true,
                message = "Waiting for wake word \"JARVIS\"",
                spokenFeedback = "",
                detectedLanguage = detectedLang,
                verifiedCompletion = false,
                ignored = true
            )
            return ignoredResult
        }

        // Stage 5 & 6: Intent Detection & Entity Extraction (Compound, Local NLU + Optional AI LLM)
        val aliases = aliasStore?.getAliases().orEmpty()
        val compoundSteps = SemanticIntentAnalyzer.analyzeCompound(
            rawInput = trimmed,
            conversationState = currentState,
            lastContactName = lastContactName,
            aliases = aliases
        )

        if (compoundSteps.size >= 2) {
            stages.add("Task Plan (${compoundSteps.size} steps)")
            stages.add("Execution")
            val completedSummaries = mutableListOf<String>()
            val incompleteSummaries = mutableListOf<String>()
            val spokenParts = mutableListOf<String>()
            var planOpenedApp: String? = null
            var pausedForDialog = false

            for ((idx, step) in compoundSteps.withIndex()) {
                if (pausedForDialog) {
                    val skippedLabel = VoiceCommandParser.describe(step.command)
                    incompleteSummaries.add("Step ${idx + 1} ($skippedLabel): Paused pending confirmation")
                    continue
                }
                val cmdForStep = when (val c = step.command) {
                    is VoiceCommand.SearchInApp ->
                        if (c.appQuery.isNullOrBlank() && !planOpenedApp.isNullOrBlank()) {
                            c.copy(appQuery = planOpenedApp)
                        } else c
                    else -> c
                }
                val res = try {
                    routeCommand(
                        rawTrimmed = trimmed,
                        command = cmdForStep,
                        currentState = _state.value,
                        lang = detectedLang,
                        privilegedMode = privilegedMode,
                        stages = stages,
                        onAnnounce = onAnnounce,
                        onPermissionRequired = onPermissionRequired
                    )
                } catch (e: Exception) {
                    ActionResult(false, e.message ?: "error", e.message ?: "error", detectedLang, false)
                }
                if (cmdForStep is VoiceCommand.OpenApp && res.success) {
                    planOpenedApp = cmdForStep.appQuery
                }
                if (res.success) {
                    completedSummaries.add("✓ ${res.message}")
                } else {
                    incompleteSummaries.add("✗ ${VoiceCommandParser.describe(cmdForStep)}: ${res.message}")
                }
                res.spokenFeedback.takeIf { it.isNotBlank() }?.let { spokenParts.add(it) }
                if (_state.value !is ConversationState.Idle) {
                    pausedForDialog = true
                }
            }
            stages.add("Result Verification")
            stages.add("Voice Response")
            val combinedMsg = buildString {
                if (completedSummaries.isNotEmpty()) {
                    append("Completed (${completedSummaries.size}): ${completedSummaries.joinToString("; ")}")
                }
                if (incompleteSummaries.isNotEmpty()) {
                    if (isNotEmpty()) append(" | ")
                    append("Incomplete (${incompleteSummaries.size}): ${incompleteSummaries.joinToString("; ")}")
                }
            }
            val combinedSpoken = spokenParts.joinToString(" ").ifBlank { combinedMsg }
            lastSpokenResponse = combinedSpoken
            val allOk = incompleteSummaries.isEmpty()
            val compoundResult = ActionResult(allOk, combinedMsg, combinedSpoken, detectedLang, allOk)
            recordTrace(executionId, trimmed, normalized, detectedLang, compoundSteps.last().entities, stages, compoundResult)
            return compoundResult
        }

        var semantic = compoundSteps.first()

        val shouldTryLlm = semantic.command is VoiceCommand.Unknown &&
            currentState !is ConversationState.AwaitingMessageBody &&
            llmClient?.isConfigured() == true

        if (shouldTryLlm) {
            llmClient?.classify(trimmed, currentState, lastContactName)?.let { llmResult ->
                semantic = llmResult
            }
        }
        stages.add("Intent Detection")
        stages.add("Entity Extraction")

        val command = semantic.command
        val entities = semantic.entities

        // Stage 7–12: Missing Info Detection -> Action Planning -> Permission Check -> Execution -> Verification -> Voice Response
        stages.add("Missing Information Detection")
        stages.add("Action Planning")

        val result = try {
            withTimeout(executionTimeoutMs) {
                routeCommand(
                    rawTrimmed = TextNormalizer.stripWakeWord(trimmed),
                    command = command,
                    currentState = currentState,
                    lang = detectedLang,
                    privilegedMode = privilegedMode,
                    stages = stages,
                    onAnnounce = onAnnounce,
                    onPermissionRequired = onPermissionRequired
                )
            }
        } catch (e: TimeoutCancellationException) {
            val timeoutMsg = when (detectedLang) {
                LanguageStyle.HINDI -> "कमांड पूरा होने में समय सीमा से अधिक देर लगी (Timeout)।"
                LanguageStyle.HINGLISH -> "Command execute होने में timeout हो गया सर, कृपया दोबारा प्रयास करें।"
                LanguageStyle.ENGLISH -> "Command execution timed out, sir. Please try again."
            }
            ActionResult(false, timeoutMsg, timeoutMsg, detectedLang, verifiedCompletion = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Preserve previous conversation context on unexpected failure without hiding reason
            val msg = when (detectedLang) {
                LanguageStyle.HINDI -> "कार्य पूरा करने में तकनीकी त्रुटि आई: ${e.message ?: "अज्ञात त्रुटि"}।"
                LanguageStyle.HINGLISH -> "Action complete करने में error आया सर: ${e.message ?: "error"}।"
                LanguageStyle.ENGLISH -> "An unexpected error occurred: ${e.message ?: "unknown error"}."
            }
            ActionResult(false, msg, msg, detectedLang, verifiedCompletion = false)
        }

        stages.add("Result Verification")
        stages.add("Voice Response")

        if (command !is VoiceCommand.RepeatLastResponse &&
            command !is VoiceCommand.StopSpeaking &&
            result.spokenFeedback.isNotBlank()
        ) {
            lastSpokenResponse = result.spokenFeedback
        }
        recordTrace(executionId, trimmed, normalized, detectedLang, entities, stages, result)
        return result
    }

    private suspend fun routeCommand(
        rawTrimmed: String,
        command: VoiceCommand,
        currentState: ConversationState,
        lang: LanguageStyle,
        privilegedMode: PrivilegedBridgeMode,
        stages: MutableList<String>,
        onAnnounce: suspend (String, LanguageStyle) -> Unit,
        onPermissionRequired: (String) -> Unit
    ): ActionResult {
        // Explicit Cancel resets pending context cleanly
        if (command is VoiceCommand.CancelAction) {
            updateState(ConversationState.Idle)
            val msg = JarvisResponses.cancelledAction(lang)
            return ActionResult(true, msg, msg, lang, verifiedCompletion = true)
        }

        // Context 1: Waiting for recipient name
        if (currentState is ConversationState.AwaitingRecipient) {
            if (command is VoiceCommand.StopListening) {
                updateState(ConversationState.Idle)
                return gateway.executeDeviceCommand(command, lang, privilegedMode)
            }
            val matchesExpectedKind = when (currentState.actionKind) {
                PendingActionKind.WHATSAPP_MESSAGE ->
                    command is VoiceCommand.SendWhatsAppMessage ||
                        command is VoiceCommand.OpenWhatsAppChat ||
                        command is VoiceCommand.Unknown
                PendingActionKind.PHONE_CALL ->
                    command is VoiceCommand.CallContact ||
                        command is VoiceCommand.Unknown
            }
            val candidateQuery = if (matchesExpectedKind) {
                when (command) {
                    is VoiceCommand.SendWhatsAppMessage -> command.contactQuery
                    is VoiceCommand.OpenWhatsAppChat -> command.contactQuery
                    is VoiceCommand.CallContact -> command.contactQuery
                    is VoiceCommand.Unknown -> rawTrimmed
                    else -> ""
                }.trim()
            } else {
                ""
            }

            if (candidateQuery.isNotEmpty()) {
                return when (currentState.actionKind) {
                    PendingActionKind.WHATSAPP_MESSAGE -> if (currentState.chatOnly) {
                        handleOpenWhatsAppChatOnly(
                            VoiceCommand.OpenWhatsAppChat(candidateQuery),
                            lang,
                            stages,
                            onPermissionRequired
                        )
                    } else {
                        handleSendWhatsApp(
                            VoiceCommand.SendWhatsAppMessage(candidateQuery, currentState.pendingMessage),
                            lang,
                            stages,
                            onPermissionRequired
                        )
                    }
                    PendingActionKind.PHONE_CALL -> handleCallContact(
                        VoiceCommand.CallContact(candidateQuery),
                        lang,
                        stages,
                        onPermissionRequired
                    )
                }
            }
        }

        // Context 2: Waiting for duplicate contact disambiguation
        if (currentState is ConversationState.AwaitingContactChoice) {
            val selectedContact = when (command) {
                is VoiceCommand.SelectOption -> currentState.options.getOrNull(command.index)
                is VoiceCommand.Unknown -> currentState.options.firstOrNull {
                    it.displayName.equals(rawTrimmed, ignoreCase = true) ||
                        it.displayName.contains(rawTrimmed, ignoreCase = true)
                }
                else -> null
            }

            if (selectedContact != null) {
                lastContactName = selectedContact.displayName
                return when (currentState.actionKind) {
                    PendingActionKind.WHATSAPP_MESSAGE ->
                        proceedWithResolvedWhatsAppContact(selectedContact, currentState.pendingMessage, lang)
                    PendingActionKind.PHONE_CALL ->
                        proceedWithResolvedCallContact(selectedContact, lang)
                }
            }

            if (command is VoiceCommand.Unknown) {
                // Preserve AwaitingContactChoice context on misunderstanding
                val clarify = JarvisResponses.clarifyWithContext(currentState, lang, unknownCounter++)
                return ActionResult(false, clarify, clarify, lang, verifiedCompletion = false)
            }
        }

        // Context 3: Waiting for WhatsApp message body
        if (currentState is ConversationState.AwaitingMessageBody) {
            if (command is VoiceCommand.StopListening) {
                updateState(ConversationState.Idle)
                return gateway.executeDeviceCommand(command, lang, privilegedMode)
            }
            val treatAsBody = command is VoiceCommand.TypeText || command is VoiceCommand.Unknown
            if (treatAsBody) {
                val bodyText = when (command) {
                    is VoiceCommand.TypeText -> command.text
                    else -> rawTrimmed
                }.trim().trimEnd('.', '।').trim()

                if (bodyText.isNotEmpty()) {
                    updateState(
                        ConversationState.AwaitingSendConfirmation(
                            contactName = currentState.contactName,
                            phoneNumber = currentState.phoneNumber,
                            messageText = bodyText,
                            chatOpened = currentState.chatOpened,
                            language = lang
                        )
                    )
                    val confirmPrompt = JarvisResponses.messageReadyConfirm(
                        currentState.contactName,
                        bodyText,
                        lang
                    )
                    return ActionResult(
                        success = true,
                        message = "Draft ready for ${currentState.contactName}: \"$bodyText\"",
                        spokenFeedback = confirmPrompt,
                        detectedLanguage = lang,
                        verifiedCompletion = true
                    )
                }
            }
        }

        // Context 4: Revising or Confirming WhatsApp send
        if (currentState is ConversationState.AwaitingSendConfirmation) {
            if (command is VoiceCommand.TypeText && command.text.isNotBlank()) {
                val revised = command.text.trim()
                updateState(currentState.copy(messageText = revised, language = lang))
                val prompt = JarvisResponses.messageReadyConfirm(currentState.contactName, revised, lang)
                return ActionResult(
                    success = true,
                    message = "Updated draft for ${currentState.contactName}: \"$revised\"",
                    spokenFeedback = prompt,
                    detectedLanguage = lang,
                    verifiedCompletion = true
                )
            }
            if (command is VoiceCommand.ConfirmAction) {
                updateState(ConversationState.Idle)
                return executeConfirmedWhatsAppSend(currentState, lang, stages, onAnnounce, onPermissionRequired)
            }
            if (command is VoiceCommand.Unknown) {
                // Preserve confirmation state & clarify
                val clarify = JarvisResponses.clarifyWithContext(currentState, lang, unknownCounter++)
                return ActionResult(false, clarify, clarify, lang, verifiedCompletion = false)
            }
        }

        // Context 5: Confirming Phone Call
        if (currentState is ConversationState.AwaitingCallConfirmation) {
            val isImplicitCallConfirm = command is VoiceCommand.CallContact &&
                (command.contactQuery.isBlank() ||
                    command.contactQuery.equals(currentState.contactName, ignoreCase = true) ||
                    command.contactQuery.lowercase(Locale.ROOT) in setOf("haan", "ha", "yes", "हाँ"))
            if (command is VoiceCommand.ConfirmAction || isImplicitCallConfirm) {
                updateState(ConversationState.Idle)
                stages.add("Permission Check")
                stages.add("Execution")
                if (!gateway.hasCallPermission()) {
                    onPermissionRequired("CALL_PHONE")
                } else {
                    onAnnounce(JarvisResponses.initiatingCall(currentState.contactName, lang), lang)
                }
                return gateway.placeCall(currentState.phoneNumber, currentState.contactName, lang)
            }
            if (command is VoiceCommand.Unknown) {
                val clarify = JarvisResponses.clarifyWithContext(currentState, lang, unknownCounter++)
                return ActionResult(false, clarify, clarify, lang, verifiedCompletion = false)
            }
        }

        // Context 6: Waiting for search query
        if (currentState is ConversationState.AwaitingSearchQuery && command is VoiceCommand.Unknown) {
            updateState(ConversationState.Idle)
            stages.add("Execution")
            return gateway.searchInApp(currentState.appQuery, rawTrimmed, lang)
        }

        // Prevent stale pending context leaks when switching to a major new task
        if (currentState !is ConversationState.Idle && isTaskSwitchingCommand(command)) {
            updateState(ConversationState.Idle)
        }

        // Fresh intent routing
        return when (command) {
            is VoiceCommand.SendWhatsAppMessage ->
                handleSendWhatsApp(command, lang, stages, onPermissionRequired)
            is VoiceCommand.CallContact ->
                handleCallContact(command, lang, stages, onPermissionRequired)
            is VoiceCommand.SearchInApp -> {
                if (command.query.isBlank()) {
                    updateState(ConversationState.AwaitingSearchQuery(command.appQuery, lang))
                    val ask = JarvisResponses.askSearchQuery(command.appQuery, lang)
                    ActionResult(true, ask, ask, lang, verifiedCompletion = true)
                } else {
                    stages.add("Execution")
                    gateway.searchInApp(command.appQuery, command.query, lang)
                }
            }
            is VoiceCommand.LearnAlias -> {
                if (aliasStore == null) {
                    val err = "Alias storage is unavailable."
                    ActionResult(false, err, err, lang, verifiedCompletion = false)
                } else {
                    aliasStore.addAlias(
                        CommandAlias(
                            id = UUID.randomUUID().toString(),
                            phrase = command.phrase,
                            target = command.target,
                            argument = command.argument
                        )
                    )
                    val okMsg = when (lang) {
                        LanguageStyle.HINDI -> "ठीक है सर, मैंने याद कर लिया: \"${command.phrase}\" मतलब ${command.target.displayLabel}।"
                        LanguageStyle.HINGLISH -> "जी सर, याद रख लिया: \"${command.phrase}\" पर ${command.target.displayLabel} चलेगा।"
                        LanguageStyle.ENGLISH -> "Got it, sir. I learned \"${command.phrase}\" for ${command.target.displayLabel}."
                    }
                    ActionResult(true, okMsg, okMsg, lang, verifiedCompletion = true)
                }
            }
            is VoiceCommand.OpenApp -> {
                lastOpenedApp = command.appQuery
                stages.add("Execution")
                gateway.executeDeviceCommand(command, lang, privilegedMode)
            }
            is VoiceCommand.CloseApp -> {
                stages.add("Permission Check")
                stages.add("Execution")
                gateway.closeApp(command.appQuery ?: lastOpenedApp, lang)
            }
            VoiceCommand.OpenContacts -> {
                stages.add("Execution")
                gateway.openContacts(lang)
            }
            VoiceCommand.GetBatteryStatus -> {
                stages.add("Execution")
                gateway.getBatteryStatus(lang)
            }
            is VoiceCommand.GetWeather -> {
                stages.add("Permission Check")
                stages.add("Execution")
                onAnnounce(JarvisResponses.checkingWeather(lang), lang)
                val targetCity = command.cityQuery?.takeIf { it.isNotBlank() }
                    ?: defaultCityProvider()?.takeIf { it.isNotBlank() }
                gateway.fetchWeather(targetCity, lang)
            }
            VoiceCommand.GetTime -> {
                stages.add("Execution")
                gateway.getCurrentTime(lang)
            }
            VoiceCommand.ConfirmAction -> {
                val msg = when (lang) {
                    LanguageStyle.HINDI -> "अभी कोई पेंडिंग पुष्टि नहीं है सर।"
                    LanguageStyle.HINGLISH -> "अभी कोई pending confirmation नहीं है सर।"
                    LanguageStyle.ENGLISH -> "There is no pending action to confirm, sir."
                }
                ActionResult(false, msg, msg, lang, verifiedCompletion = false)
            }
            VoiceCommand.Help -> {
                val msg = JarvisResponses.helpOverview(lang)
                ActionResult(true, msg, msg, lang, verifiedCompletion = true)
            }
            VoiceCommand.WakeOnly -> {
                awakeUntilMillis = clock() + 15_000L
                val msg = when (lang) {
                    LanguageStyle.HINDI -> "जी सर, सुन रहा हूँ — बताइए क्या करना है?"
                    LanguageStyle.HINGLISH -> "जी सर, सुन रहा हूँ — बोलिए?"
                    LanguageStyle.ENGLISH -> "Yes sir, I'm listening."
                }
                ActionResult(true, msg, msg, lang, verifiedCompletion = true)
            }
            VoiceCommand.ClearMemory -> {
                clearMemory()
                val msg = when (lang) {
                    LanguageStyle.HINDI -> "जी सर, मैंने पिछली बातचीत की मेमोरी साफ़ कर दी है।"
                    LanguageStyle.HINGLISH -> "जी सर, मैंने conversation memory clear कर दी है।"
                    LanguageStyle.ENGLISH -> "Conversation memory cleared, sir."
                }
                ActionResult(true, msg, msg, lang, verifiedCompletion = true)
            }
            is VoiceCommand.ReadNotifications -> {
                stages.add("Permission Check")
                stages.add("Execution")
                gateway.readNotifications(command.filterApp, lang)
            }
            VoiceCommand.ReadScreen -> {
                stages.add("Permission Check")
                stages.add("Execution")
                gateway.readCurrentScreen(lang)
            }
            VoiceCommand.GetDeviceInfo -> {
                stages.add("Execution")
                gateway.getDeviceInfo(lang)
            }
            is VoiceCommand.OpenWhatsAppChat -> handleOpenWhatsAppChatOnly(command, lang, stages, onPermissionRequired)
            is VoiceCommand.ComposeSms -> handleComposeSms(command, lang, stages, onPermissionRequired)
            is VoiceCommand.ComposeEmail -> {
                stages.add("Execution")
                gateway.composeEmail(command.recipientQuery, command.subject, command.body, lang)
            }
            is VoiceCommand.ManageTask -> handleManageTask(command, lang, stages)
            VoiceCommand.StopSpeaking -> ActionResult(true, "Speech stopped.", "", lang, verifiedCompletion = true)
            VoiceCommand.RepeatLastResponse -> {
                val repeated = lastSpokenResponse
                if (repeated.isNullOrBlank()) {
                    val emptyMsg = when (lang) {
                        LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "दोहराने के लिए अभी कोई पिछला जवाब उपलब्ध नहीं है सर।"
                        LanguageStyle.ENGLISH -> "There is no previous response to repeat yet, sir."
                    }
                    ActionResult(false, emptyMsg, emptyMsg, lang, verifiedCompletion = false)
                } else {
                    ActionResult(true, "Repeating: $repeated", repeated, lang, verifiedCompletion = true)
                }
            }
            is VoiceCommand.ChatReply -> {
                ActionResult(true, command.message, command.message, lang, verifiedCompletion = true)
            }
            is VoiceCommand.SelectOption -> {
                val clarify = JarvisResponses.clarifyWithContext(currentState, lang, unknownCounter++)
                ActionResult(false, clarify, clarify, lang, verifiedCompletion = false)
            }
            is VoiceCommand.Unknown -> {
                // Preserve previous context if any, ask clarifying question & suggest supported action
                val clarify = JarvisResponses.clarifyWithContext(currentState, lang, unknownCounter++)
                ActionResult(
                    success = false,
                    message = "Unrecognized: \"$rawTrimmed\"",
                    spokenFeedback = clarify,
                    detectedLanguage = lang,
                    verifiedCompletion = false
                )
            }
            else -> {
                if (command is VoiceCommand.MediaControl &&
                    command.action == MediaAction.PLAY &&
                    !lastOpenedApp.isNullOrBlank()
                ) {
                    val lastLower = lastOpenedApp!!.lowercase(Locale.ROOT)
                    val isSearchMediaApp = listOf("youtube", "chrome", "spotify", "music", "play")
                        .any { lastLower.contains(it) }
                    val followUpMatch = Regex(
                        """^(?:ab|अब|phir|फिर)?\s*(?:is\s*par|ispe|यहाँ)?\s*(.+?)\s+(?:chalao|lagao|bajao|play(?:\s+karo)?|चलाओ|बजाओ)$""",
                        RegexOption.IGNORE_CASE
                    ).find(rawTrimmed.trim().trimEnd('.', '।'))
                    val searchTopic = followUpMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    if (isSearchMediaApp && searchTopic.isNotEmpty() &&
                        searchTopic.lowercase(Locale.ROOT) !in setOf("playback", "resume", "pause")
                    ) {
                        stages.add("Execution")
                        return gateway.searchInApp(lastOpenedApp, searchTopic, lang)
                    }
                }
                if (command is VoiceCommand.StopListening) {
                    updateState(ConversationState.Idle)
                }
                stages.add("Permission Check")
                stages.add("Execution")
                gateway.executeDeviceCommand(command, lang, privilegedMode)
            }
        }
    }

    private fun isTaskSwitchingCommand(command: VoiceCommand): Boolean = when (command) {
        is VoiceCommand.OpenApp,
        is VoiceCommand.CloseApp,
        is VoiceCommand.Navigate,
        is VoiceCommand.SearchInApp,
        is VoiceCommand.CallContact,
        is VoiceCommand.SendWhatsAppMessage,
        is VoiceCommand.OpenWhatsAppChat,
        is VoiceCommand.ComposeSms,
        is VoiceCommand.ComposeEmail,
        VoiceCommand.OpenContacts,
        is VoiceCommand.OpenSettings,
        is VoiceCommand.SetAlarm,
        is VoiceCommand.SetTimer,
        is VoiceCommand.SetReminder,
        is VoiceCommand.ManageTask,
        is VoiceCommand.NavigateMaps,
        is VoiceCommand.ReadNotifications,
        VoiceCommand.ReadScreen,
        VoiceCommand.GetDeviceInfo,
        VoiceCommand.ClearMemory,
        VoiceCommand.StopListening -> true
        else -> false
    }

    private suspend fun handleOpenWhatsAppChatOnly(
        command: VoiceCommand.OpenWhatsAppChat,
        lang: LanguageStyle,
        stages: MutableList<String>,
        onPermissionRequired: (String) -> Unit
    ): ActionResult {
        stages.add("Permission Check")
        if (!gateway.hasContactsPermission()) {
            onPermissionRequired("READ_CONTACTS")
            val msg = JarvisResponses.contactsPermissionNeeded(lang)
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }
        if (!gateway.isWhatsAppInstalled()) {
            val msg = when (lang) {
                LanguageStyle.HINDI -> "इस डिवाइस पर WhatsApp इंस्टॉल नहीं है सर।"
                LanguageStyle.HINGLISH -> "इस phone में WhatsApp installed नहीं है सर।"
                LanguageStyle.ENGLISH -> "WhatsApp is not installed on this device, sir."
            }
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }
        if (command.contactQuery.isBlank()) {
            updateState(
                ConversationState.AwaitingRecipient(
                    actionKind = PendingActionKind.WHATSAPP_MESSAGE,
                    pendingMessage = null,
                    language = lang,
                    chatOnly = true
                )
            )
            val ask = when (lang) {
                LanguageStyle.HINDI -> "जी सर, किस कॉन्टैक्ट की WhatsApp चैट खोलनी है?"
                LanguageStyle.HINGLISH -> "जी सर, किस contact की WhatsApp chat खोलनी है?"
                LanguageStyle.ENGLISH -> "Which contact's WhatsApp chat would you like to open, sir?"
            }
            return ActionResult(true, ask, ask, lang, verifiedCompletion = true)
        }
        val matches = gateway.findMatchingContacts(command.contactQuery)
        if (matches.isEmpty()) {
            val msg = JarvisResponses.contactNotFound(command.contactQuery, lang)
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }
        if (matches.size > 1) {
            updateState(
                ConversationState.AwaitingContactChoice(
                    actionKind = PendingActionKind.WHATSAPP_MESSAGE,
                    options = matches.take(4),
                    pendingMessage = null,
                    language = lang
                )
            )
            val prompt = JarvisResponses.duplicateContactsFound(command.contactQuery, matches, lang)
            return ActionResult(true, prompt, prompt, lang, verifiedCompletion = true)
        }
        val contact = matches.first()
        lastContactName = contact.displayName
        updateState(ConversationState.Idle)
        stages.add("Execution")
        val openRes = gateway.openWhatsAppChat(contact.phoneNumber, null)
        return if (openRes.success) {
            val spoken = JarvisResponses.openingWhatsAppChat(contact.displayName, lang)
            ActionResult(true, "Opened WhatsApp chat for ${contact.displayName}", spoken, lang, verifiedCompletion = true)
        } else {
            openRes.copy(detectedLanguage = lang, verifiedCompletion = false)
        }
    }

    private suspend fun handleComposeSms(
        command: VoiceCommand.ComposeSms,
        lang: LanguageStyle,
        stages: MutableList<String>,
        onPermissionRequired: (String) -> Unit
    ): ActionResult {
        if (command.contactQuery.isBlank()) {
            val msg = when (lang) {
                LanguageStyle.HINDI -> "सर, किसको SMS भेजना है?"
                LanguageStyle.HINGLISH -> "सर, किसको SMS भेजना है?"
                LanguageStyle.ENGLISH -> "Who would you like to send the SMS to, sir?"
            }
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }
        stages.add("Permission Check")
        if (!gateway.hasContactsPermission()) {
            onPermissionRequired("READ_CONTACTS")
            val msg = JarvisResponses.contactsPermissionNeeded(lang)
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }
        val matches = gateway.findMatchingContacts(command.contactQuery)
        if (matches.isEmpty()) {
            val msg = JarvisResponses.contactNotFound(command.contactQuery, lang)
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }
        val contact = matches.first()
        lastContactName = contact.displayName
        stages.add("Execution")
        return gateway.composeSms(contact.phoneNumber, contact.displayName, command.messageText, lang)
    }

    private fun handleManageTask(
        command: VoiceCommand.ManageTask,
        lang: LanguageStyle,
        stages: MutableList<String>
    ): ActionResult {
        stages.add("Execution")
        val store = taskStore ?: return ActionResult(
            false,
            "Task memory store is unavailable.",
            detectedLanguage = lang,
            verifiedCompletion = false
        )
        return when (command.action) {
            TaskCommandAction.ADD -> {
                val title = command.title?.trim().orEmpty().ifEmpty { "Saved Task" }
                store.addTask(
                    JarvisTask(
                        id = UUID.randomUUID().toString(),
                        title = title,
                        dueNote = if (command.repeatRule.name != "NONE") command.repeatRule.label else "",
                        repeatRule = command.repeatRule,
                        completed = false,
                        createdAtMillis = clock()
                    )
                )
                val repeatText = if (command.repeatRule.name != "NONE") " (${command.repeatRule.label})" else ""
                val msg = when (lang) {
                    LanguageStyle.HINDI -> "जी सर, \"$title\"$repeatText को आपके टास्क लिस्ट में जोड़ दिया है।"
                    LanguageStyle.HINGLISH -> "जी सर, \"$title\"$repeatText को task list में save कर दिया है।"
                    LanguageStyle.ENGLISH -> "Saved task \"$title\"$repeatText to your memory, sir."
                }
                ActionResult(true, "Saved task: $title$repeatText", msg, lang, verifiedCompletion = true)
            }
            TaskCommandAction.LIST -> {
                val tasks = store.getTasks().filterNot { it.completed }
                val msg = if (tasks.isEmpty()) {
                    when (lang) {
                        LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "अभी कोई पेंडिंग टास्क सेव नहीं है सर।"
                        LanguageStyle.ENGLISH -> "You have no pending tasks right now, sir."
                    }
                } else {
                    val summary = tasks.take(5).mapIndexed { i, t -> "${i + 1}. ${t.title}" }.joinToString(", ")
                    when (lang) {
                        LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "सर, आपके ${tasks.size} पेंडिंग टास्क हैं: $summary।"
                        LanguageStyle.ENGLISH -> "You have ${tasks.size} pending tasks: $summary."
                    }
                }
                ActionResult(true, msg, msg, lang, verifiedCompletion = true)
            }
            TaskCommandAction.COMPLETE -> {
                val query = command.title?.trim().orEmpty()
                val match = store.getTasks().firstOrNull { !it.completed && it.title.contains(query, ignoreCase = true) }
                if (match != null) {
                    store.toggleTaskCompleted(match.id)
                    val msg = when (lang) {
                        LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "जी सर, \"${match.title}\" पूरा चिह्नित कर दिया है।"
                        LanguageStyle.ENGLISH -> "Marked task \"${match.title}\" as completed, sir."
                    }
                    ActionResult(true, "Completed task: ${match.title}", msg, lang, verifiedCompletion = true)
                } else {
                    val msg = when (lang) {
                        LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "\"$query\" नाम का कोई पेंडिंग टास्क नहीं मिला सर।"
                        LanguageStyle.ENGLISH -> "No matching pending task found for \"$query\", sir."
                    }
                    ActionResult(false, msg, msg, lang, verifiedCompletion = false)
                }
            }
        }
    }

    private suspend fun handleSendWhatsApp(
        command: VoiceCommand.SendWhatsAppMessage,
        lang: LanguageStyle,
        stages: MutableList<String>,
        onPermissionRequired: (String) -> Unit
    ): ActionResult {
        if (command.contactQuery.isBlank()) {
            updateState(
                ConversationState.AwaitingRecipient(
                    actionKind = PendingActionKind.WHATSAPP_MESSAGE,
                    pendingMessage = command.messageText,
                    language = lang
                )
            )
            val ask = JarvisResponses.askRecipient(PendingActionKind.WHATSAPP_MESSAGE, lang)
            return ActionResult(true, ask, ask, lang, verifiedCompletion = true)
        }

        stages.add("Permission Check")
        if (!gateway.hasContactsPermission()) {
            onPermissionRequired("READ_CONTACTS")
            val msg = JarvisResponses.contactsPermissionNeeded(lang)
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }

        if (!gateway.isWhatsAppInstalled()) {
            val msg = when (lang) {
                LanguageStyle.HINDI -> "इस डिवाइस पर WhatsApp इंस्टॉल नहीं है सर।"
                LanguageStyle.HINGLISH -> "इस phone में WhatsApp installed नहीं है सर।"
                LanguageStyle.ENGLISH -> "WhatsApp is not installed on this device, sir."
            }
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }

        val matches = gateway.findMatchingContacts(command.contactQuery)
        if (matches.isEmpty()) {
            val msg = JarvisResponses.contactNotFound(command.contactQuery, lang)
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }

        if (matches.size > 1) {
            updateState(
                ConversationState.AwaitingContactChoice(
                    actionKind = PendingActionKind.WHATSAPP_MESSAGE,
                    options = matches.take(4),
                    pendingMessage = command.messageText,
                    language = lang
                )
            )
            val prompt = JarvisResponses.duplicateContactsFound(command.contactQuery, matches, lang)
            return ActionResult(
                success = true,
                message = "Multiple contacts matched \"${command.contactQuery}\": ${matches.take(4).joinToString { it.displayName }}",
                spokenFeedback = prompt,
                detectedLanguage = lang,
                verifiedCompletion = true
            )
        }

        val contact = matches.first()
        lastContactName = contact.displayName
        return proceedWithResolvedWhatsAppContact(contact, command.messageText, lang)
    }

    private fun proceedWithResolvedWhatsAppContact(
        contact: ContactEntry,
        messageText: String?,
        lang: LanguageStyle
    ): ActionResult {
        val body = messageText?.trim().orEmpty()
        return if (body.isEmpty()) {
            updateState(
                ConversationState.AwaitingMessageBody(
                    contactName = contact.displayName,
                    phoneNumber = contact.phoneNumber,
                    chatOpened = false,
                    language = lang
                )
            )
            val askBody = JarvisResponses.askMessageBody(contact.displayName, lang)
            ActionResult(
                success = true,
                message = "Selected ${contact.displayName}. Waiting for message text.",
                spokenFeedback = askBody,
                detectedLanguage = lang,
                verifiedCompletion = true
            )
        } else {
            updateState(
                ConversationState.AwaitingSendConfirmation(
                    contactName = contact.displayName,
                    phoneNumber = contact.phoneNumber,
                    messageText = body,
                    chatOpened = false,
                    language = lang
                )
            )
            val askConfirm = JarvisResponses.messageReadyConfirm(contact.displayName, body, lang)
            ActionResult(
                success = true,
                message = "Message ready for ${contact.displayName}: \"$body\"",
                spokenFeedback = askConfirm,
                detectedLanguage = lang,
                verifiedCompletion = true
            )
        }
    }

    private suspend fun executeConfirmedWhatsAppSend(
        pending: ConversationState.AwaitingSendConfirmation,
        lang: LanguageStyle,
        stages: MutableList<String>,
        onAnnounce: suspend (String, LanguageStyle) -> Unit,
        onPermissionRequired: (String) -> Unit = {}
    ): ActionResult {
        stages.add("Execution")
        val openResult = gateway.openWhatsAppChat(pending.phoneNumber, pending.messageText)
        if (!openResult.success) {
            return openResult.copy(detectedLanguage = lang, verifiedCompletion = false)
        }
        onAnnounce(JarvisResponses.openingWhatsAppChat(pending.contactName, lang), lang)

        if (!gateway.isAccessibilityEnabled()) {
            onPermissionRequired("ACCESSIBILITY")
            val msg = JarvisResponses.messagePreparedOnly(pending.contactName, lang)
            return ActionResult(
                success = true,
                message = "Opened WhatsApp chat for ${pending.contactName} with drafted message (Accessibility Service off — manual Send required).",
                spokenFeedback = msg,
                detectedLanguage = lang,
                verifiedCompletion = false
            )
        }

        // Prefill via Accessibility if available, then attempt verified send
        val drafted = gateway.prepareWhatsAppDraft(pending.messageText)
        val verifiedSent = if (drafted) {
            gateway.sendWhatsAppAndVerify(pending.messageText)
        } else {
            false
        }

        return if (verifiedSent) {
            val msg = JarvisResponses.messageSentVerified(pending.contactName, lang)
            ActionResult(
                success = true,
                message = "Verified sent to ${pending.contactName}: \"${pending.messageText}\"",
                spokenFeedback = msg,
                detectedLanguage = lang,
                verifiedCompletion = true
            )
        } else {
            // Honest status: chat opened & prefilled, but sending could not be verified automatically
            val msg = JarvisResponses.messagePreparedOnly(pending.contactName, lang)
            ActionResult(
                success = true,
                message = "Opened WhatsApp chat for ${pending.contactName} with prefilled message (send not auto-verified).",
                spokenFeedback = msg,
                detectedLanguage = lang,
                verifiedCompletion = false
            )
        }
    }

    private suspend fun handleCallContact(
        command: VoiceCommand.CallContact,
        lang: LanguageStyle,
        stages: MutableList<String>,
        onPermissionRequired: (String) -> Unit
    ): ActionResult {
        if (command.contactQuery.isBlank()) {
            updateState(
                ConversationState.AwaitingRecipient(
                    actionKind = PendingActionKind.PHONE_CALL,
                    pendingMessage = null,
                    language = lang
                )
            )
            val ask = JarvisResponses.askRecipient(PendingActionKind.PHONE_CALL, lang)
            return ActionResult(true, ask, ask, lang, verifiedCompletion = true)
        }

        // Allow direct calling of spoken phone numbers without requiring Contacts lookup
        val rawDigits = command.contactQuery.replace(Regex("""[^\d+]"""), "")
        if (rawDigits.count(Char::isDigit) >= 6 && command.contactQuery.none(Char::isLetter)) {
            val directContact = ContactEntry(displayName = rawDigits, phoneNumber = rawDigits)
            return proceedWithResolvedCallContact(directContact, lang)
        }

        stages.add("Permission Check")
        if (!gateway.hasContactsPermission()) {
            onPermissionRequired("READ_CONTACTS")
            val msg = JarvisResponses.contactsPermissionNeeded(lang)
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }

        val matches = gateway.findMatchingContacts(command.contactQuery)
        if (matches.isEmpty()) {
            val msg = JarvisResponses.contactNotFound(command.contactQuery, lang)
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }

        if (matches.size > 1) {
            updateState(
                ConversationState.AwaitingContactChoice(
                    actionKind = PendingActionKind.PHONE_CALL,
                    options = matches.take(4),
                    pendingMessage = null,
                    language = lang
                )
            )
            val prompt = JarvisResponses.duplicateContactsFound(command.contactQuery, matches, lang)
            return ActionResult(
                success = true,
                message = "Multiple contacts matched \"${command.contactQuery}\": ${matches.take(4).joinToString { it.displayName }}",
                spokenFeedback = prompt,
                detectedLanguage = lang,
                verifiedCompletion = true
            )
        }

        val contact = matches.first()
        lastContactName = contact.displayName
        return proceedWithResolvedCallContact(contact, lang)
    }

    private fun proceedWithResolvedCallContact(
        contact: ContactEntry,
        lang: LanguageStyle
    ): ActionResult {
        updateState(
            ConversationState.AwaitingCallConfirmation(
                contactName = contact.displayName,
                phoneNumber = contact.phoneNumber,
                language = lang
            )
        )
        val prompt = JarvisResponses.contactFoundConfirmCall(contact, lang)
        return ActionResult(
            success = true,
            message = "Found ${contact.displayName} (${contact.phoneNumber}). Awaiting call confirmation.",
            spokenFeedback = prompt,
            detectedLanguage = lang,
            verifiedCompletion = true
        )
    }

    private fun recordTrace(
        executionId: String,
        raw: String,
        normalized: String,
        lang: LanguageStyle,
        entities: ExtractedEntities,
        stages: List<String>,
        result: ActionResult
    ) {
        _lastPipelineTrace.value = PipelineTrace(
            executionId = executionId,
            rawTranscript = raw,
            normalizedTranscript = normalized,
            detectedLanguage = lang,
            entities = entities,
            stagesCompleted = stages,
            result = result
        )
    }
}
