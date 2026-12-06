package com.voicemobile.controller.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class CommandExample(
    val title: String,
    val english: String,
    val hinglish: String,
    val hindi: String,
    val testPhrase: String
)

private data class CommandCategory(
    val name: String,
    val examples: List<CommandExample>
)

private val commandCategories = listOf(
    CommandCategory(
        name = "Conversational Calling, WhatsApp & Info",
        examples = listOf(
            CommandExample(
                title = "WhatsApp Message (Natural Phrasings)",
                english = "Send a message to Suraj saying I am coming home",
                hinglish = "WhatsApp par Suraj bhai ko message bhejo / Suraj bhai ko text kar do",
                hindi = "सूरज भाई को व्हाट्सएप मैसेज भेजो",
                testPhrase = "WhatsApp par Suraj bhai ko message bhejo"
            ),
            CommandExample(
                title = "Smart Calling (with duplicate check & confirmation)",
                english = "Call my brother",
                hinglish = "Papa ko phone lagao / Suraj ko call karo",
                hindi = "पापा को फोन लगाओ",
                testPhrase = "Papa ko phone lagao"
            ),
            CommandExample(
                title = "Battery, Capabilities & Contacts",
                english = "What's the battery level? / What can you do?",
                hinglish = "Battery kitni hai? / Tum kya kar sakte ho? / Contacts kholo",
                hindi = "बैटरी कितनी है? / तुम क्या कर सकते हो?",
                testPhrase = "Battery kitni hai?"
            ),
            CommandExample(
                title = "Search Inside Apps",
                english = "Search shoes on Amazon / Search inside YouTube for lofi",
                hinglish = "YouTube pe lofi music search karo",
                hindi = "यूट्यूब पर लोफी म्यूजिक खोजो",
                testPhrase = "YouTube pe lofi music search karo"
            ),
            CommandExample(
                title = "Live Weather",
                english = "What's the weather? / Weather in Delhi",
                hinglish = "Mujhe weather batao / Delhi ka mausam batao",
                hindi = "मुझे मौसम बताओ",
                testPhrase = "Mujhe weather batao"
            ),
            CommandExample(
                title = "Current Time",
                english = "What's the time?",
                hinglish = "Time kya hua hai? / Abhi kitne baje hain?",
                hindi = "समय क्या हुआ है?",
                testPhrase = "What's the time?"
            )
        )
    ),
    CommandCategory(
        name = "App Launching",
        examples = listOf(
            CommandExample(
                title = "Open any installed app",
                english = "Open WhatsApp / launch YouTube",
                hinglish = "WhatsApp kholo / YouTube chalu karo",
                hindi = "व्हाट्सएप खोलो / यूट्यूब खोलो",
                testPhrase = "open Settings"
            )
        )
    ),
    CommandCategory(
        name = "Global Navigation & System",
        examples = listOf(
            CommandExample(
                title = "Go Back",
                english = "back / go back",
                hinglish = "back jao / piche jao",
                hindi = "वापस जाओ / बैक",
                testPhrase = "back jao"
            ),
            CommandExample(
                title = "Home Screen",
                english = "home / go home",
                hinglish = "home jao / ghar jao",
                hindi = "होम जाओ",
                testPhrase = "home jao"
            ),
            CommandExample(
                title = "Recent Apps",
                english = "recents / recent apps",
                hinglish = "recent dikhao",
                hindi = "रीसेंट ऐप्स",
                testPhrase = "recents"
            ),
            CommandExample(
                title = "Notifications & Quick Settings",
                english = "open notifications / quick settings",
                hinglish = "notification kholo / quick settings",
                hindi = "नोटिफिकेशन खोलो",
                testPhrase = "open notifications"
            ),
            CommandExample(
                title = "Screenshot & Lock Screen (API 28+)",
                english = "take screenshot / lock screen",
                hinglish = "screenshot lo / phone lock karo",
                hindi = "स्क्रीनशॉट लो / लॉक स्क्रीन",
                testPhrase = "take screenshot"
            )
        )
    ),
    CommandCategory(
        name = "Screen Interaction (Tap, Scroll, Type)",
        examples = listOf(
            CommandExample(
                title = "Tap UI Element by Label",
                english = "tap search / click login",
                hinglish = "search pe tap karo / submit dabao",
                hindi = "सर्च दबाओ",
                testPhrase = "tap search"
            ),
            CommandExample(
                title = "Scroll Screen",
                english = "scroll down / scroll up / scroll left / right",
                hinglish = "niche scroll karo / upar jao",
                hindi = "नीचे स्क्रॉल करो / ऊपर जाओ",
                testPhrase = "scroll down"
            ),
            CommandExample(
                title = "Type Into Text Field",
                english = "type hello world",
                hinglish = "Likho, main 10 minute mein aa raha hoon",
                hindi = "लिखो नमस्ते",
                testPhrase = "type hello world"
            )
        )
    ),
    CommandCategory(
        name = "Device Hardware & Settings",
        examples = listOf(
            CommandExample(
                title = "Volume & Mute",
                english = "volume up / volume down / mute",
                hinglish = "volume badhao / awaz kam karo",
                hindi = "वॉल्यूम बढ़ाओ / आवाज कम करो",
                testPhrase = "volume badhao"
            ),
            CommandExample(
                title = "Flashlight / Torch",
                english = "torch on / torch off",
                hinglish = "torch jalao / torch band karo",
                hindi = "टॉर्च ऑन / टॉर्च ऑफ",
                testPhrase = "torch on"
            ),
            CommandExample(
                title = "System Settings Shortcuts",
                english = "open wifi settings / bluetooth settings",
                hinglish = "Wi-Fi settings kholo / display settings",
                hindi = "वाईफाई सेटिंग्स / सेटिंग्स खोलो",
                testPhrase = "Wi-Fi settings kholo"
            )
        )
    ),
    CommandCategory(
        name = "Date, Alarms, Timers & Reminders",
        examples = listOf(
            CommandExample(
                title = "Today's Date & Day",
                english = "What is today's date?",
                hinglish = "Aaj ki tarikh kya hai?",
                hindi = "आज की तारीख क्या है?",
                testPhrase = "Aaj ki tarikh kya hai?"
            ),
            CommandExample(
                title = "Set Alarm",
                english = "Set alarm for 7:30 AM",
                hinglish = "Subah 7 baje ka alarm lagao",
                hindi = "सुबह 7 बजे का अलार्म लगाओ",
                testPhrase = "Subah 7 baje ka alarm lagao"
            ),
            CommandExample(
                title = "Countdown Timer",
                english = "Set timer for 5 minutes",
                hinglish = "5 minute ka timer lagao",
                hindi = "5 मिनट का टाइमर लगाओ",
                testPhrase = "5 minute ka timer lagao"
            ),
            CommandExample(
                title = "Calendar Reminder",
                english = "Remind me to drink water in 30 minutes",
                hinglish = "Meeting ka reminder lagao",
                hindi = "मीटिंग का रिमाइंडर लगाओ",
                testPhrase = "Meeting ka reminder lagao"
            )
        )
    ),
    CommandCategory(
        name = "Media, Brightness, Maps & Notifications",
        examples = listOf(
            CommandExample(
                title = "Music / Media Controls",
                english = "Play music / pause music / next track",
                hinglish = "Gaana chalao / music pause karo / agla gaana",
                hindi = "गाना चलाओ / म्यूजिक रोको / अगला गाना",
                testPhrase = "Gaana chalao"
            ),
            CommandExample(
                title = "Screen Brightness Control",
                english = "Brightness up / brightness 60% / auto brightness",
                hinglish = "Brightness badhao / brightness kam karo",
                hindi = "स्क्रीन की चमक बढ़ाओ",
                testPhrase = "Brightness 60%"
            ),
            CommandExample(
                title = "Google Maps Navigation",
                english = "Navigate to New Delhi Railway Station",
                hinglish = "Taj Mahal ka rasta dikhao",
                hindi = "ताजमहल का रास्ता दिखाओ",
                testPhrase = "Taj Mahal ka rasta dikhao"
            ),
            CommandExample(
                title = "Smart Notification Summary (Privacy Protected)",
                english = "Read my notifications / WhatsApp notifications",
                hinglish = "Notifications padho / WhatsApp notification batao",
                hindi = "नोटिफिकेशन पढ़ो / ज़रूरी सूचना बताओ",
                testPhrase = "Notifications padho"
            )
        )
    ),
    CommandCategory(
        name = "Multi-Action, Wake Word & Memory",
        examples = listOf(
            CommandExample(
                title = "Compound Voice Commands",
                english = "Torch on and volume up / Open YouTube and search lofi",
                hinglish = "Torch on karo aur volume badhao",
                hindi = "टॉर्च चालू करो और वॉल्यूम बढ़ाओ",
                testPhrase = "Torch on karo aur volume badhao"
            ),
            CommandExample(
                title = "Teach Custom Alias",
                english = "Learn morning means torch on",
                hinglish = "Jab main bolun batti jala to torch on karo",
                hindi = "सीखो बत्ती जला मतलब टॉर्च ऑन",
                testPhrase = "Jab main bolun batti jala to torch on karo"
            ),
            CommandExample(
                title = "Clear Conversation Memory",
                english = "Clear memory / reset conversation",
                hinglish = "Memory clear karo",
                hindi = "मेमोरी क्लियर करो",
                testPhrase = "Memory clear karo"
            )
        )
    ),
    CommandCategory(
        name = "Screen Awareness, Communication, Tasks & Plans",
        examples = listOf(
            CommandExample(
                title = "Read Active Screen & Buttons",
                english = "What is on my screen? / Read screen",
                hinglish = "Screen par kya hai? / Screen padho",
                hindi = "स्क्रीन पर क्या है? / स्क्रीन पढ़ो",
                testPhrase = "Screen par kya hai?"
            ),
            CommandExample(
                title = "Device Info & Storage",
                english = "Tell me device info / Android version",
                hinglish = "Device info batao / Phone storage kitni hai",
                hindi = "डिवाइस जानकारी बताओ",
                testPhrase = "Device info batao"
            ),
            CommandExample(
                title = "SMS & Email Drafts",
                english = "Send SMS to Suraj / Draft email to Amit",
                hinglish = "Suraj ko SMS bhejo hello / Amit ko email likho",
                hindi = "सूरज को SMS भेजो / अमित को ईमेल लिखो",
                testPhrase = "Suraj ko SMS bhejo hello"
            ),
            CommandExample(
                title = "Open Specific WhatsApp Chat",
                english = "Open Amit's WhatsApp chat",
                hinglish = "WhatsApp kholo aur Amit ka chat kholo",
                hindi = "अमित की व्हाट्सएप चैट खोलो",
                testPhrase = "WhatsApp kholo aur Amit ka chat kholo"
            ),
            CommandExample(
                title = "Multi-Step Execution Plan",
                english = "Open YouTube, search music and set volume 30%",
                hinglish = "JARVIS, YouTube kholo, music search karo aur volume 30 percent kar do",
                hindi = "यूट्यूब खोलो, म्यूजिक खोजो और वॉल्यूम 30 प्रतिशत कर दो",
                testPhrase = "JARVIS, YouTube kholo, music search karo aur volume 30 percent kar do"
            ),
            CommandExample(
                title = "Tasks, Repeating Reminders & Repeat",
                english = "Add task buy milk / Repeat last response / Stop speaking",
                hinglish = "Task add karo buy milk / Repeat karo / Chup raho",
                hindi = "टास्क जोड़ो / फिर से बोलो / चुप रहो",
                testPhrase = "Task add karo buy milk"
            )
        )
    )
)

@Composable
fun CommandsGuideScreen(
    onTryCommand: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "JARVIS Multilingual Voice Guide",
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Speak in Hindi, English, or Hinglish — JARVIS detects your language automatically. Tap play to test any command.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items(commandCategories) { category ->
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = category.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    category.examples.forEach { example ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = example.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "EN: ${example.english}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Hinglish: ${example.hinglish}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "HI: ${example.hindi}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalIconButton(
                                onClick = { onTryCommand(example.testPhrase) }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Try ${example.testPhrase}"
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
