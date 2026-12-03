package com.voicemobile.controller

import com.voicemobile.controller.domain.parser.AppNameMatcher
import com.voicemobile.controller.domain.parser.LaunchableAppInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppNameMatcherTest {

    private val sampleApps = listOf(
        LaunchableAppInfo("WhatsApp", "com.whatsapp"),
        LaunchableAppInfo("YouTube", "com.google.android.youtube"),
        LaunchableAppInfo("Google Chrome", "com.android.chrome"),
        LaunchableAppInfo("Camera", "com.android.camera2"),
        LaunchableAppInfo("Phone", "com.google.android.dialer"),
        LaunchableAppInfo("Google Maps", "com.google.android.apps.maps"),
        LaunchableAppInfo("Play Store", "com.android.vending"),
        LaunchableAppInfo("Calculator", "com.google.android.calculator")
    )

    @Test
    fun `matches exact and partial English app names`() {
        assertEquals("com.whatsapp", AppNameMatcher.findBestMatch("whatsapp", sampleApps)?.packageName)
        assertEquals("com.google.android.youtube", AppNameMatcher.findBestMatch("YouTube", sampleApps)?.packageName)
        assertEquals("com.android.chrome", AppNameMatcher.findBestMatch("chrome", sampleApps)?.packageName)
    }

    @Test
    fun `matches Hindi Devanagari app names via transliteration aliases`() {
        assertEquals("com.whatsapp", AppNameMatcher.findBestMatch("व्हाट्सएप", sampleApps)?.packageName)
        assertEquals("com.google.android.youtube", AppNameMatcher.findBestMatch("यूट्यूब", sampleApps)?.packageName)
        assertEquals("com.android.camera2", AppNameMatcher.findBestMatch("कैमरा", sampleApps)?.packageName)
        assertEquals("com.google.android.dialer", AppNameMatcher.findBestMatch("फोन", sampleApps)?.packageName)
    }

    @Test
    fun `matches synonyms and slight speech recognition typos`() {
        assertEquals("com.android.vending", AppNameMatcher.findBestMatch("playstore", sampleApps)?.packageName)
        assertEquals("com.google.android.calculator", AppNameMatcher.findBestMatch("calc", sampleApps)?.packageName)
        assertEquals("com.whatsapp", AppNameMatcher.findBestMatch("whatsap", sampleApps)?.packageName)
    }

    @Test
    fun `returns null when no installed app matches`() {
        assertNull(AppNameMatcher.findBestMatch("nonexistentappxyz", sampleApps))
        assertNull(AppNameMatcher.findBestMatch("", sampleApps))
    }
}
