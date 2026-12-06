package com.voicemobile.controller

import com.voicemobile.controller.domain.model.NavigationTarget
import com.voicemobile.controller.domain.model.ScrollDirection
import com.voicemobile.controller.domain.model.SettingsSection
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.model.VolumeAction
import com.voicemobile.controller.domain.parser.VoiceCommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandParserTest {

    @Test
    fun `parses open app commands in English, Hinglish, and Hindi`() {
        assertEquals(
            VoiceCommand.OpenApp("whatsapp"),
            VoiceCommandParser.parse("open WhatsApp")
        )
        assertEquals(
            VoiceCommand.OpenApp("youtube"),
            VoiceCommandParser.parse("YouTube kholo")
        )
        assertEquals(
            VoiceCommand.OpenApp("chrome"),
            VoiceCommandParser.parse("please launch Chrome app")
        )
        assertEquals(
            VoiceCommand.OpenApp("instagram"),
            VoiceCommandParser.parse("Instagram chalu karo")
        )
        assertEquals(
            VoiceCommand.OpenApp("व्हाट्सएप"),
            VoiceCommandParser.parse("व्हाट्सएप खोलो")
        )
    }

    @Test
    fun `parses global navigation and system actions`() {
        assertEquals(VoiceCommand.Navigate(NavigationTarget.BACK), VoiceCommandParser.parse("back jao"))
        assertEquals(VoiceCommand.Navigate(NavigationTarget.BACK), VoiceCommandParser.parse("go back"))
        assertEquals(VoiceCommand.Navigate(NavigationTarget.BACK), VoiceCommandParser.parse("वापस जाओ"))

        assertEquals(VoiceCommand.Navigate(NavigationTarget.HOME), VoiceCommandParser.parse("home jao"))
        assertEquals(VoiceCommand.Navigate(NavigationTarget.HOME), VoiceCommandParser.parse("go home"))
        assertEquals(VoiceCommand.Navigate(NavigationTarget.HOME), VoiceCommandParser.parse("होम जाओ"))

        assertEquals(VoiceCommand.Navigate(NavigationTarget.RECENTS), VoiceCommandParser.parse("recent apps"))
        assertEquals(VoiceCommand.Navigate(NavigationTarget.NOTIFICATIONS), VoiceCommandParser.parse("open notifications"))
        assertEquals(VoiceCommand.Navigate(NavigationTarget.QUICK_SETTINGS), VoiceCommandParser.parse("quick settings"))
        assertEquals(VoiceCommand.Navigate(NavigationTarget.LOCK_SCREEN), VoiceCommandParser.parse("lock screen"))
        assertEquals(VoiceCommand.Navigate(NavigationTarget.LOCK_SCREEN), VoiceCommandParser.parse("phone lock karo"))
        assertEquals(VoiceCommand.Navigate(NavigationTarget.SCREENSHOT), VoiceCommandParser.parse("take screenshot"))
        assertEquals(VoiceCommand.Navigate(NavigationTarget.SCREENSHOT), VoiceCommandParser.parse("screenshot lo"))
    }

    @Test
    fun `parses scroll directions across languages`() {
        assertEquals(VoiceCommand.Scroll(ScrollDirection.DOWN), VoiceCommandParser.parse("scroll down"))
        assertEquals(VoiceCommand.Scroll(ScrollDirection.DOWN), VoiceCommandParser.parse("niche scroll karo"))
        assertEquals(VoiceCommand.Scroll(ScrollDirection.DOWN), VoiceCommandParser.parse("नीचे जाओ"))

        assertEquals(VoiceCommand.Scroll(ScrollDirection.UP), VoiceCommandParser.parse("scroll up"))
        assertEquals(VoiceCommand.Scroll(ScrollDirection.UP), VoiceCommandParser.parse("upar jao"))
        assertEquals(VoiceCommand.Scroll(ScrollDirection.LEFT), VoiceCommandParser.parse("swipe left"))
        assertEquals(VoiceCommand.Scroll(ScrollDirection.RIGHT), VoiceCommandParser.parse("scroll right"))
    }

    @Test
    fun `parses tap element commands`() {
        assertEquals(VoiceCommand.TapTarget("search"), VoiceCommandParser.parse("tap search"))
        assertEquals(VoiceCommand.TapTarget("login"), VoiceCommandParser.parse("click on login button"))
        assertEquals(VoiceCommand.TapTarget("submit"), VoiceCommandParser.parse("submit par click karo"))
        assertEquals(VoiceCommand.TapTarget("settings"), VoiceCommandParser.parse("settings dabao"))
        assertEquals(VoiceCommand.TapTarget("सर्च"), VoiceCommandParser.parse("सर्च दबाओ"))
    }

    @Test
    fun `parses type commands and preserves payload text`() {
        assertEquals(
            VoiceCommand.TypeText("hello world"),
            VoiceCommandParser.parse("type hello world")
        )
        assertEquals(
            VoiceCommand.TypeText("Open WhatsApp"),
            VoiceCommandParser.parse("type Open WhatsApp")
        )
        assertEquals(
            VoiceCommand.TypeText("namaste dosto"),
            VoiceCommandParser.parse("likho namaste dosto")
        )
        assertEquals(
            VoiceCommand.TypeText("good morning"),
            VoiceCommandParser.parse("good morning likho")
        )
        assertEquals(
            VoiceCommand.TypeText("नमस्ते"),
            VoiceCommandParser.parse("लिखो नमस्ते")
        )
    }

    @Test
    fun `parses volume and mute commands`() {
        assertEquals(VoiceCommand.Volume(VolumeAction.UP), VoiceCommandParser.parse("volume badhao"))
        assertEquals(VoiceCommand.Volume(VolumeAction.DOWN), VoiceCommandParser.parse("volume kam karo"))
        assertEquals(VoiceCommand.Volume(VolumeAction.DOWN), VoiceCommandParser.parse("awaz kam karo"))
        assertEquals(VoiceCommand.Volume(VolumeAction.UP), VoiceCommandParser.parse("वॉल्यूम बढ़ाओ"))
        assertEquals(VoiceCommand.Volume(VolumeAction.MUTE), VoiceCommandParser.parse("mute karo"))
        assertEquals(VoiceCommand.Volume(VolumeAction.UNMUTE), VoiceCommandParser.parse("unmute"))
        assertEquals(VoiceCommand.Volume(VolumeAction.MAX), VoiceCommandParser.parse("volume full"))
    }

    @Test
    fun `parses torch on off and toggle`() {
        assertEquals(VoiceCommand.Torch(true), VoiceCommandParser.parse("torch on"))
        assertEquals(VoiceCommand.Torch(false), VoiceCommandParser.parse("torch off"))
        assertEquals(VoiceCommand.Torch(true), VoiceCommandParser.parse("flashlight jalao"))
        assertEquals(VoiceCommand.Torch(false), VoiceCommandParser.parse("torch band karo"))
        assertEquals(VoiceCommand.Torch(null), VoiceCommandParser.parse("torch"))
    }

    @Test
    fun `parses settings shortcuts before open app`() {
        assertEquals(VoiceCommand.OpenSettings(SettingsSection.WIFI), VoiceCommandParser.parse("Wi-Fi settings kholo"))
        assertEquals(VoiceCommand.OpenSettings(SettingsSection.WIFI), VoiceCommandParser.parse("open wifi"))
        assertEquals(VoiceCommand.OpenSettings(SettingsSection.BLUETOOTH), VoiceCommandParser.parse("bluetooth settings"))
        assertEquals(VoiceCommand.OpenSettings(SettingsSection.ACCESSIBILITY), VoiceCommandParser.parse("open accessibility settings"))
        assertEquals(VoiceCommand.OpenSettings(SettingsSection.DISPLAY), VoiceCommandParser.parse("display settings kholo"))
        assertEquals(VoiceCommand.OpenSettings(SettingsSection.GENERAL), VoiceCommandParser.parse("settings kholo"))
    }

    @Test
    fun `parses control commands and unknown fallback`() {
        assertEquals(VoiceCommand.StopListening, VoiceCommandParser.parse("stop listening"))
        assertEquals(VoiceCommand.Help, VoiceCommandParser.parse("commands dikhao"))
        assertTrue(VoiceCommandParser.parse("") is VoiceCommand.Unknown)
        assertTrue(VoiceCommandParser.parse("tell me a random joke") is VoiceCommand.Unknown)
    }

    @Test
    fun `parses JARVIS conversational messaging, calling, weather, and time`() {
        assertEquals(
            VoiceCommand.SendWhatsAppMessage("suraj bhai", null),
            VoiceCommandParser.parse("Jarvis, Suraj bhai ko message bhejo.")
        )
        assertEquals(
            VoiceCommand.SendWhatsAppMessage("Suraj", "I am coming home"),
            VoiceCommandParser.parse("Send a message to Suraj saying I am coming home.")
        )
        assertEquals(
            VoiceCommand.CallContact("brother"),
            VoiceCommandParser.parse("Call my brother.")
        )
        assertEquals(
            VoiceCommand.CallContact("papa"),
            VoiceCommandParser.parse("Papa ko phone lagao.")
        )
        assertEquals(
            VoiceCommand.CallContact("suraj bhai"),
            VoiceCommandParser.parse("Jarvis, Suraj bhai ko call karo.")
        )
        assertEquals(
            VoiceCommand.GetWeather(null),
            VoiceCommandParser.parse("Mujhe weather batao.")
        )
        assertEquals(
            VoiceCommand.GetWeather("delhi"),
            VoiceCommandParser.parse("Delhi ka weather batao")
        )
        assertEquals(
            VoiceCommand.GetTime,
            VoiceCommandParser.parse("What's the time?")
        )
        assertEquals(
            VoiceCommand.TypeText("main 10 minute mein aa raha hoon"),
            VoiceCommandParser.parse("Likho, main 10 minute mein aa raha hoon.")
        )
        assertEquals(VoiceCommand.ConfirmAction, VoiceCommandParser.parse("Haan bhej do"))
        assertEquals(VoiceCommand.CancelAction, VoiceCommandParser.parse("Mat bhejo"))
    }
}
