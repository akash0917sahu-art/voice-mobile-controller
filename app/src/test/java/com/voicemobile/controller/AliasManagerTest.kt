package com.voicemobile.controller

import com.voicemobile.controller.domain.model.CommandAlias
import com.voicemobile.controller.domain.model.NavigationTarget
import com.voicemobile.controller.domain.model.SafeAliasTarget
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.parser.AliasMatcher
import com.voicemobile.controller.domain.parser.InMemoryAliasStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AliasManagerTest {

    @Test
    fun `matches learned user aliases to safe built-in commands`() {
        val store = InMemoryAliasStore()
        store.addAlias(CommandAlias("1", "ghar le chalo", SafeAliasTarget.NAVIGATE_HOME))
        store.addAlias(CommandAlias("2", "videos chalao", SafeAliasTarget.OPEN_APP, "YouTube"))

        val homeMatch = AliasMatcher.match("Jarvis, ghar le chalo!", store.getAliases())
        assertEquals(VoiceCommand.Navigate(NavigationTarget.HOME), homeMatch?.second)

        val appMatch = AliasMatcher.match("videos chalao", store.getAliases())
        assertEquals(VoiceCommand.OpenApp("YouTube"), appMatch?.second)

        store.removeAlias("1")
        assertNull(AliasMatcher.match("ghar le chalo", store.getAliases()))
    }

    @Test
    fun `rejects open app alias without argument`() {
        assertNull(SafeAliasTarget.OPEN_APP.toVoiceCommand(null))
        assertNull(SafeAliasTarget.OPEN_APP.toVoiceCommand("   "))
    }
}
