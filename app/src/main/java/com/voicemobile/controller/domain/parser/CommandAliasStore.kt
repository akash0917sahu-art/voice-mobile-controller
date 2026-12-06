package com.voicemobile.controller.domain.parser

import com.voicemobile.controller.domain.model.CommandAlias
import com.voicemobile.controller.domain.model.VoiceCommand
import java.util.Locale

interface CommandAliasStore {
    fun getAliases(): List<CommandAlias>
    fun addAlias(alias: CommandAlias)
    fun removeAlias(id: String)
}

class InMemoryAliasStore(initial: List<CommandAlias> = emptyList()) : CommandAliasStore {
    private val items = initial.toMutableList()

    override fun getAliases(): List<CommandAlias> = items.toList()

    override fun addAlias(alias: CommandAlias) {
        items.removeAll { it.phrase.equals(alias.phrase, ignoreCase = true) }
        items.add(alias)
    }

    override fun removeAlias(id: String) {
        items.removeAll { it.id == id }
    }
}

object AliasMatcher {
    fun match(rawInput: String, aliases: List<CommandAlias>): Pair<CommandAlias, VoiceCommand>? {
        val normInput = TextNormalizer.normalizeForNlu(rawInput)
        if (normInput.isEmpty()) return null

        for (alias in aliases) {
            val normPhrase = TextNormalizer.normalizeForNlu(alias.phrase)
            if (normPhrase.isNotEmpty() && normInput == normPhrase) {
                val cmd = alias.target.toVoiceCommand(alias.argument)
                if (cmd != null) return alias to cmd
            }
        }
        return null
    }
}
