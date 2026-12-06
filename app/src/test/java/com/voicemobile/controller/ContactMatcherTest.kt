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
        ContactEntry("Mummy", "+919855556666"),
        ContactEntry("Ramesh Sharma", "+919877778888"),
        ContactEntry("Priya Singh", "+919899990000")
    )

    @Test
    fun `matches contact stripping honorifics and descriptors like bhai and dost`() {
        assertEquals("Suraj Kumar", ContactMatcher.findBestMatch("Suraj bhai", contacts)?.displayName)
        assertEquals("Suraj Kumar", ContactMatcher.findBestMatch("सूरज भाई", contacts)?.displayName)
        assertEquals("Suraj Kumar", ContactMatcher.findBestMatch("dost Suraj", contacts)?.displayName)
    }

    @Test
    fun `transliterates arbitrary Hindi Devanagari names to Latin contacts`() {
        assertEquals("Ramesh Sharma", ContactMatcher.findBestMatch("रमेश", contacts)?.displayName)
        assertEquals("Priya Singh", ContactMatcher.findBestMatch("प्रिया", contacts)?.displayName)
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
