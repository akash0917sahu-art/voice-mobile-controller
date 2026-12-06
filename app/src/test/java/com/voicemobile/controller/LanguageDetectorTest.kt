package com.voicemobile.controller

import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.parser.LanguageDetector
import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageDetectorTest {

    @Test
    fun `detects English utterances`() {
        assertEquals(LanguageStyle.ENGLISH, LanguageDetector.detect("Open WhatsApp."))
        assertEquals(LanguageStyle.ENGLISH, LanguageDetector.detect("Open WhatsApp sir"))
        assertEquals(LanguageStyle.ENGLISH, LanguageDetector.detect("What's the time sir?"))
        assertEquals(LanguageStyle.ENGLISH, LanguageDetector.detect("Call my brother."))
        assertEquals(LanguageStyle.ENGLISH, LanguageDetector.detect("Send a message to Suraj saying I am coming home."))
        assertEquals(LanguageStyle.ENGLISH, LanguageDetector.detect("What's the time?"))
    }

    @Test
    fun `detects Hinglish utterances`() {
        assertEquals(LanguageStyle.HINGLISH, LanguageDetector.detect("WhatsApp kholo."))
        assertEquals(LanguageStyle.HINGLISH, LanguageDetector.detect("Jarvis, Suraj bhai ko message bhejo."))
        assertEquals(LanguageStyle.HINGLISH, LanguageDetector.detect("Papa ko phone lagao."))
        assertEquals(LanguageStyle.HINGLISH, LanguageDetector.detect("Mujhe weather batao."))
        assertEquals(LanguageStyle.HINGLISH, LanguageDetector.detect("Likho, main 10 minute mein aa raha hoon."))
    }

    @Test
    fun `detects Hindi Devanagari utterances`() {
        assertEquals(LanguageStyle.HINDI, LanguageDetector.detect("व्हाट्सएप खोलो"))
        assertEquals(LanguageStyle.HINDI, LanguageDetector.detect("मुझे मौसम बताओ"))
        assertEquals(LanguageStyle.HINDI, LanguageDetector.detect("पापा को फोन लगाओ"))
        assertEquals(LanguageStyle.HINDI, LanguageDetector.detect("समय क्या हुआ है"))
    }
}
