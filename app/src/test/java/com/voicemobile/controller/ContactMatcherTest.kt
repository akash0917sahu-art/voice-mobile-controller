package com.voicemobile.controller

import com.voicemobile.controller.domain.parser.ContactEntry
import com.voicemobile.controller.domain.parser.ContactMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContactMatcherTest {

    private val contacts = listOf(
        ContactEntry("Suraj Kumar", "+919876543210"),
        ContactEntry("Papa", "+919811112222"),
        ContactEntry("Brother Rahul", "+919833334444"),
        ContactEntry("Mummy", "+919855556666")
    )

    @Test
    fun `matches contact stripping honorifics like bhai`() {
        assertEquals("Suraj Kumar", ContactMatcher.findBestMatch("Suraj bhai", contacts)?.displayName)
        assertEquals("Suraj Kumar", ContactMatcher.findBestMatch("सूरज भाई", contacts)?.displayName)
    }

    @Test
    fun `matches relation queries like brother and papa`() {
        assertEquals("Papa", ContactMatcher.findBestMatch("Papa", contacts)?.displayName)
        assertEquals("Papa", ContactMatcher.findBestMatch("पापा", contacts)?.displayName)
        assertEquals("Brother Rahul", ContactMatcher.findBestMatch("brother", contacts)?.displayName)
    }

    @Test
    fun `returns null when contact does not exist`() {
        assertNull(ContactMatcher.findBestMatch("Unknown Person", contacts))
    }
}
