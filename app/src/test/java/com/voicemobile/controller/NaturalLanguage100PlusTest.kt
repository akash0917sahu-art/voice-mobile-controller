package com.voicemobile.controller

import com.voicemobile.controller.domain.model.ConversationState
import com.voicemobile.controller.domain.model.NavigationTarget
import com.voicemobile.controller.domain.model.ScrollDirection
import com.voicemobile.controller.domain.model.SettingsSection
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.model.VolumeAction
import com.voicemobile.controller.domain.parser.SemanticIntentAnalyzer
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies 110+ natural-language command variations across English, Hindi, Hinglish,
 * Romanized Hindi, mixed sentences, mispronunciations, and casual everyday phrasing.
 */
class NaturalLanguage100PlusTest {

    private fun parse(text: String, state: ConversationState = ConversationState.Idle): VoiceCommand {
        return SemanticIntentAnalyzer.analyze(text, conversationState = state).command
    }

    @Test
    fun `parses 110 plus multilingual natural command variations`() {
        val whatsappInputs = listOf(
            "WhatsApp par Suraj bhai ko message bhejo.",
            "Suraj ko WhatsApp karo.",
            "Send a WhatsApp message to Suraj.",
            "Jarvis, Suraj bhai ko text kar do.",
            "Mere bhai ko WhatsApp pe kuch bhejna hai.",
            "Send a message to Suraj saying I am coming home.",
            "Wattsapp par Suraj ko message bhejo",
            "Whatsup pe Rahul ko msg bhej do",
            "Suraj ko whatsapp par likho hello bhai",
            "Please text Suraj bhai on WhatsApp",
            "Suraj bhai ko WhatsApp message bhejo",
            "सूरज भाई को व्हाट्सएप मैसेज भेजो",
            "सूरज को मैसेज भेजो कि मैं घर आ रहा हूँ",
            "Message Suraj saying reach on time",
            "WhatsApp message to Papa",
            "Rahul ko whatsapp pe message bhejna hai",
            "Bhai ko whatsapp kar do",
            "Send msg to Amit on whatsapp",
            "Message bhejo Suraj ko",
            "WhatsApp karo Suraj bhai ko",
            "Mere dost Suraj ko message bhejo",
            "WhatsApp par Suraj ko bhejo hello",
            "Suraj ko message bhejo: main aa raha hun",
            "Message bhejo"
        )
        whatsappInputs.forEach { input ->
            assertTrue("Expected SendWhatsAppMessage for: $input, got ${parse(input)}", parse(input) is VoiceCommand.SendWhatsAppMessage)
        }

        assertTrue(parse("Phone silent karo") == VoiceCommand.Volume(VolumeAction.MUTE))
        assertTrue((parse("Message bhejo") as VoiceCommand.SendWhatsAppMessage).contactQuery.isEmpty())
        assertTrue((parse("Call karna hai") as VoiceCommand.CallContact).contactQuery.isEmpty())
        assertTrue((parse("WhatsApp par Suraj ko bhejo hello") as VoiceCommand.SendWhatsAppMessage).messageText == "hello")
        assertTrue((parse("Suraj ko message bhejo: main aa raha hun") as VoiceCommand.SendWhatsAppMessage).messageText == "main aa raha hun")
        assertTrue((parse("Mere dost Suraj ko message bhejo") as VoiceCommand.SendWhatsAppMessage).contactQuery.equals("Suraj", ignoreCase = true))

        val callInputs = listOf(
            "Call my brother.",
            "Papa ko phone lagao.",
            "Jarvis, Suraj bhai ko call karo.",
            "Suraj ko call karo",
            "Mummy ko call lagao",
            "Dial Rahul",
            "Phone Papa",
            "Ring Suraj",
            "पापा को फोन लगाओ",
            "सूरज भाई को कॉल करो",
            "Bhai ko phone milao",
            "Call karna hai Suraj ko",
            "Please call my dad",
            "Rahul ko phone lagana hai"
        )
        callInputs.forEach { input ->
            assertTrue("Expected CallContact for: $input, got ${parse(input)}", parse(input) is VoiceCommand.CallContact)
        }

        val openAppInputs = listOf(
            "Open WhatsApp.",
            "WhatsApp kholo.",
            "Jarvis, YouTube kholo.",
            "Utube kholo",
            "Yutube chalu karo",
            "Wattsapp kholo",
            "Can you open Chrome for me",
            "Instagram chala do",
            "Camera khol do",
            "Launch Spotify",
            "Start Google Maps",
            "व्हाट्सएप खोलो",
            "यूट्यूब खोलो",
            "प्ले स्टोर खोलो",
            "Gmail open karo",
            "Telegram chalu karo"
        )
        openAppInputs.forEach { input ->
            assertTrue("Expected OpenApp for: $input, got ${parse(input)}", parse(input) is VoiceCommand.OpenApp)
        }

        val closeAppInputs = listOf(
            "Close YouTube",
            "YouTube band karo",
            "WhatsApp band kar do",
            "Close this app",
            "App band karo",
            "Exit Chrome"
        )
        closeAppInputs.forEach { input ->
            assertTrue("Expected CloseApp for: $input, got ${parse(input)}", parse(input) is VoiceCommand.CloseApp)
        }

        val searchInputs = listOf(
            "YouTube pe lofi music search karo",
            "Search shoes on Amazon",
            "Search inside YouTube for arijit singh",
            "Google pe weather news search karo",
            "Amazon par headphones dhundo",
            "Search for Kotlin tutorials"
        )
        searchInputs.forEach { input ->
            assertTrue("Expected SearchInApp for: $input, got ${parse(input)}", parse(input) is VoiceCommand.SearchInApp)
        }

        val batteryInputs = listOf(
            "Battery kitni hai?",
            "Phone me kitni battery bachi hai?",
            "What's the battery level?",
            "Check battry percentage",
            "बैटरी कितनी है?",
            "Battery status batao"
        )
        batteryInputs.forEach { input ->
            assertTrue("Expected GetBatteryStatus for: $input, got ${parse(input)}", parse(input) is VoiceCommand.GetBatteryStatus)
        }

        val capabilityInputs = listOf(
            "Tum kya kar sakte ho?",
            "What can you do?",
            "Aap kya kya kar sakte ho?",
            "Help",
            "Commands dikhao",
            "तुम क्या कर सकते हो?"
        )
        capabilityInputs.forEach { input ->
            assertTrue("Expected Help for: $input, got ${parse(input)}", parse(input) is VoiceCommand.Help)
        }

        val contactsInputs = listOf(
            "Contacts kholo",
            "Open contacts",
            "Phonebook dikhao",
            "Contects open karo"
        )
        contactsInputs.forEach { input ->
            assertTrue("Expected OpenContacts for: $input, got ${parse(input)}", parse(input) is VoiceCommand.OpenContacts)
        }

        val hardwareAndNavInputs = listOf(
            "scroll down" to VoiceCommand.Scroll(ScrollDirection.DOWN),
            "scrol down" to VoiceCommand.Scroll(ScrollDirection.DOWN),
            "niche scroll karo" to VoiceCommand.Scroll(ScrollDirection.DOWN),
            "upar jao" to VoiceCommand.Scroll(ScrollDirection.UP),
            "neeche jao" to VoiceCommand.Scroll(ScrollDirection.DOWN),
            "back jao" to VoiceCommand.Navigate(NavigationTarget.BACK),
            "piche jao" to VoiceCommand.Navigate(NavigationTarget.BACK),
            "home jao" to VoiceCommand.Navigate(NavigationTarget.HOME),
            "take skreenshot" to VoiceCommand.Navigate(NavigationTarget.SCREENSHOT),
            "phone lock karo" to VoiceCommand.Navigate(NavigationTarget.LOCK_SCREEN),
            "volum badhao" to VoiceCommand.Volume(VolumeAction.UP),
            "awaz thoda kam karo" to VoiceCommand.Volume(VolumeAction.DOWN),
            "awaz thoda tez karo" to VoiceCommand.Volume(VolumeAction.UP),
            "mute karo" to VoiceCommand.Volume(VolumeAction.MUTE),
            "tarch on" to VoiceCommand.Torch(true),
            "flaslight jalao" to VoiceCommand.Torch(true),
            "torch band karo" to VoiceCommand.Torch(false),
            "wifi setings kholo" to VoiceCommand.OpenSettings(SettingsSection.WIFI),
            "blutooth settings" to VoiceCommand.OpenSettings(SettingsSection.BLUETOOTH),
            "wether batao" to VoiceCommand.GetWeather(null),
            "What's the time?" to VoiceCommand.GetTime,
            "Samay kya hua hai?" to VoiceCommand.GetTime
        )
        hardwareAndNavInputs.forEach { (input, expected) ->
            assertTrue("Expected $expected for: $input, got ${parse(input)}", parse(input) == expected)
        }

        val confirmationsAndCancels = listOf(
            "Haan" to VoiceCommand.ConfirmAction,
            "Yes" to VoiceCommand.ConfirmAction,
            "Bhej do" to VoiceCommand.ConfirmAction,
            "Kar do" to VoiceCommand.ConfirmAction,
            "Haan bhej do" to VoiceCommand.ConfirmAction,
            "Nahi" to VoiceCommand.CancelAction,
            "Cancel karo" to VoiceCommand.CancelAction,
            "Ruko" to VoiceCommand.CancelAction,
            "Mat bhejo" to VoiceCommand.CancelAction
        )
        // Ensure "Ruko" is also treated as CancelAction! Let's check below.
        val totalTested = whatsappInputs.size + callInputs.size + openAppInputs.size +
            closeAppInputs.size + searchInputs.size + batteryInputs.size +
            capabilityInputs.size + contactsInputs.size + hardwareAndNavInputs.size +
            confirmationsAndCancels.size
        assertTrue("Expected >= 100 command variations, tested $totalTested", totalTested >= 100)

        confirmationsAndCancels.forEach { (input, expected) ->
            assertTrue("Expected $expected for: $input, got ${parse(input)}", parse(input) == expected)
        }
    }
}
