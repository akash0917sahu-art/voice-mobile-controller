package com.voicemobile.controller.domain.model

import com.voicemobile.controller.domain.parser.ContactEntry

/**
 * Generates natural, polite, non-robotic JARVIS responses in Hindi, Hinglish, and English.
 * Hinglish uses Devanagari Hindi combined with natural English tech words (e.g., WhatsApp,
 * message, call) so Android Hindi/Indian TTS pronounces every word smoothly.
 */
object JarvisResponses {

    fun openingApp(appLabel: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "जी सर, $appLabel खोल रहा हूँ।"
        LanguageStyle.ENGLISH -> "Yes sir, opening $appLabel."
    }

    fun appNotFound(query: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI -> "माफ़ कीजिए सर, \"$query\" ऐप इस फ़ोन में नहीं मिला।"
        LanguageStyle.HINGLISH -> "Sorry सर, \"$query\" app इस phone में नहीं मिला।"
        LanguageStyle.ENGLISH -> "Sorry sir, I could not find an installed app matching \"$query\"."
    }

    fun openingWhatsAppChat(contactName: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI, LanguageStyle.HINGLISH ->
            "जी सर, $contactName की WhatsApp चैट खोल रहा हूँ।"
        LanguageStyle.ENGLISH ->
            "Opening $contactName's WhatsApp chat, sir."
    }

    fun askRecipient(actionKind: PendingActionKind, lang: LanguageStyle): String = when (actionKind) {
        PendingActionKind.WHATSAPP_MESSAGE -> when (lang) {
            LanguageStyle.HINDI -> "जी सर, किस कॉन्टैक्ट को व्हाट्सएप संदेश भेजना है?"
            LanguageStyle.HINGLISH -> "जी सर, किसको WhatsApp message भेजना है?"
            LanguageStyle.ENGLISH -> "Who would you like to send the WhatsApp message to, sir?"
        }
        PendingActionKind.PHONE_CALL -> when (lang) {
            LanguageStyle.HINDI -> "जी सर, किस कॉन्टैक्ट को कॉल करना है?"
            LanguageStyle.HINGLISH -> "जी सर, किसको call करना है?"
            LanguageStyle.ENGLISH -> "Who would you like me to call, sir?"
        }
    }

    fun askMessageBody(contactName: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI -> "जी सर, $contactName को क्या संदेश भेजना है?"
        LanguageStyle.HINGLISH -> "सर, $contactName को क्या message भेजना है?"
        LanguageStyle.ENGLISH -> "What message would you like to send to $contactName, sir?"
    }

    fun messageReadyConfirm(contactName: String, message: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI ->
            "$contactName को \"$message\" संदेश भेजने के लिए तैयार है। क्या मैं इसे कन्फर्म करूँ?"
        LanguageStyle.HINGLISH ->
            "$contactName को \"$message\" message भेजने के लिए ready है। Confirm करूँ?"
        LanguageStyle.ENGLISH ->
            "Your message \"$message\" for $contactName is ready. Should I open WhatsApp and confirm sending?"
    }

    fun messagePreparedOnly(contactName: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI ->
            "मैंने $contactName की WhatsApp चैट खोलकर संदेश लिख दिया है, लेकिन अपने आप भेजने की पुष्टि नहीं हो सकी। कृपया Send दबाएँ।"
        LanguageStyle.HINGLISH ->
            "मैंने $contactName की WhatsApp चैट खोलकर message prefill कर दिया है, लेकिन auto-send verify नहीं हो पाया। कृपया WhatsApp में Send बटन दबाएँ।"
        LanguageStyle.ENGLISH ->
            "I opened $contactName's WhatsApp chat with your message drafted, but I could not verify automatic sending. Please tap Send in WhatsApp."
    }

    fun messageSentVerified(contactName: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI ->
            "जी सर, आपका संदेश $contactName को सफलतापूर्वक भेज दिया गया है। आप WhatsApp में जाकर देख सकते हैं।"
        LanguageStyle.HINGLISH ->
            "जी सर, आपका मैसेज $contactName को भेज दिया गया है। आप WhatsApp में जाकर देख सकते हैं।"
        LanguageStyle.ENGLISH ->
            "Done, sir. Your message has been sent to $contactName. You can check it in WhatsApp."
    }

    fun duplicateContactsFound(
        query: String,
        options: List<ContactEntry>,
        lang: LanguageStyle
    ): String {
        val numbered = options.take(4).mapIndexed { index, contact ->
            "${index + 1}. ${contact.displayName}"
        }.joinToString(", ")
        return when (lang) {
            LanguageStyle.HINDI ->
                "सर, \"$query\" से मिलते-जुलते ${options.size} कॉन्टैक्ट मिले हैं: $numbered। कृपया नंबर या पूरा नाम बताएं।"
            LanguageStyle.HINGLISH ->
                "सर, \"$query\" नाम के ${options.size} contacts मिले हैं: $numbered। किसको चुनूँ?"
            LanguageStyle.ENGLISH ->
                "Sir, I found ${options.size} contacts matching \"$query\": $numbered. Which one should I choose?"
        }
    }

    fun contactFoundConfirmCall(contact: ContactEntry, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI ->
            "सर, ${contact.displayName} के कॉन्टैक्ट में नंबर ${contact.phoneNumber} मिला है। क्या मैं कॉल लगाऊँ?"
        LanguageStyle.HINGLISH ->
            "सर, ${contact.displayName} के contact में ये नंबर मिला है। Call करूँ?"
        LanguageStyle.ENGLISH ->
            "Sir, I found ${contact.displayName} (${contact.phoneNumber}) in your contacts. Should I place the call?"
    }

    fun initiatingCall(contactName: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI, LanguageStyle.HINGLISH ->
            "जी सर, $contactName को कॉल लगाया जा रहा है।"
        LanguageStyle.ENGLISH ->
            "Placing the call to $contactName now, sir."
    }

    fun openedDialerOnly(contactName: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI, LanguageStyle.HINGLISH ->
            "जी सर, $contactName का नंबर डायलर में खोल दिया है। डायरेक्ट कॉल के लिए Phone permission दें।"
        LanguageStyle.ENGLISH ->
            "I opened the dialer with $contactName's number. Grant Phone permission for direct calling, or tap Call."
    }

    fun contactNotFound(query: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI -> "कॉन्टैक्ट नहीं मिला: \"$query\"।"
        LanguageStyle.HINGLISH -> "\"$query\" का कॉन्टैक्ट नहीं मिला सर।"
        LanguageStyle.ENGLISH -> "Contact not found for \"$query\", sir."
    }

    fun contactsPermissionNeeded(lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI ->
            "सर, कॉन्टैक्ट्स देखने के लिए Contacts permission ज़रूरी है। Control स्क्रीन पर 'Contacts & Calling' कार्ड में Grant दबाएँ।"
        LanguageStyle.HINGLISH ->
            "सर, contacts देखने के लिए Contacts permission ज़रूरी है। Control स्क्रीन पर 'Contacts & Calling' card में Grant दबाएँ।"
        LanguageStyle.ENGLISH ->
            "Sir, Contacts permission is required. Please tap Grant on the 'Contacts & Calling' card on the Control screen."
    }

    fun accessibilityPermissionNeeded(lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI ->
            "सर, स्क्रीन कंट्रोल और ऑटोमेशन के लिए Accessibility Service चालू करना ज़रूरी है। Permission कार्ड से Enable दबाएँ।"
        LanguageStyle.HINGLISH ->
            "सर, इस काम के लिए Accessibility Service ऑन होना ज़रूरी है। Permission card में Enable दबाएँ।"
        LanguageStyle.ENGLISH ->
            "Sir, please enable the Accessibility Service from the Permission card so I can interact with the screen."
    }

    fun cancelledAction(lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI -> "ठीक है सर, यह कार्य रद्द कर दिया गया है।"
        LanguageStyle.HINGLISH -> "ठीक है सर, cancel कर दिया है।"
        LanguageStyle.ENGLISH -> "Understood, sir. Cancelled."
    }

    fun noInternet(lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "इंटरनेट कनेक्शन उपलब्ध नहीं है।"
        LanguageStyle.ENGLISH -> "No internet connection is available right now, sir."
    }

    fun checkingWeather(lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI -> "जी सर, अभी का मौसम देख रहा हूँ।"
        LanguageStyle.HINGLISH -> "जी सर, अभी का weather check कर रहा हूँ।"
        LanguageStyle.ENGLISH -> "Checking the current weather for you, sir."
    }

    fun currentTime(formattedTime: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI -> "जी सर, अभी $formattedTime बजे हैं।"
        LanguageStyle.HINGLISH -> "जी सर, अभी $formattedTime हो रहे हैं।"
        LanguageStyle.ENGLISH -> "It is currently $formattedTime, sir."
    }

    fun currentDate(formattedDate: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI -> "जी सर, आज $formattedDate है।"
        LanguageStyle.HINGLISH -> "जी सर, आज की तारीख $formattedDate है।"
        LanguageStyle.ENGLISH -> "Today is $formattedDate, sir."
    }

    fun batteryStatus(percent: Int, isCharging: Boolean, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI -> if (isCharging) {
            "सर, आपके फ़ोन की बैटरी $percent प्रतिशत है और अभी चार्ज हो रही है।"
        } else {
            "सर, आपके फ़ोन की बैटरी $percent प्रतिशत है।"
        }
        LanguageStyle.HINGLISH -> if (isCharging) {
            "सर, आपके phone की battery $percent% है और charging पर लगी है।"
        } else {
            "सर, आपके phone की battery $percent% है।"
        }
        LanguageStyle.ENGLISH -> if (isCharging) {
            "Sir, your phone's battery is at $percent percent and currently charging."
        } else {
            "Sir, your phone's battery is at $percent percent."
        }
    }

    fun helpOverview(lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI ->
            "सर, मैं आपके फ़ोन के समर्थित ऐप्स, कॉल, व्हाट्सएप संदेश, बैटरी, मौसम, समय और सेटिंग्स को नियंत्रित करने में मदद कर सकता हूँ।"
        LanguageStyle.HINGLISH ->
            "सर, मैं आपके phone के supported apps, calls, WhatsApp messages, battery, weather, time और settings control करने में मदद कर सकता हूँ।"
        LanguageStyle.ENGLISH ->
            "Sir, I can help control your supported apps, phone calls, WhatsApp messages, battery status, weather, time, and device settings."
    }

    fun askSearchQuery(appQuery: String?, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI -> if (appQuery.isNullOrBlank()) {
            "क्या खोजना है सर?"
        } else {
            "$appQuery में क्या खोजना है सर?"
        }
        LanguageStyle.HINGLISH -> if (appQuery.isNullOrBlank()) {
            "क्या search करना है सर?"
        } else {
            "$appQuery में क्या search करना है सर?"
        }
        LanguageStyle.ENGLISH -> if (appQuery.isNullOrBlank()) {
            "What would you like to search for, sir?"
        } else {
            "What should I search in $appQuery, sir?"
        }
    }

    fun clarifyWithContext(state: ConversationState, lang: LanguageStyle, variationIndex: Int): String {
        return when (state) {
            is ConversationState.AwaitingSendConfirmation,
            is ConversationState.AwaitingCallConfirmation -> when (lang) {
                LanguageStyle.HINDI -> "माफ़ कीजिए सर, समझ नहीं आया। क्या मैं इसे कन्फर्म करूँ ('हाँ') या रद्द करूँ ('नहीं')?"
                LanguageStyle.HINGLISH -> "समझ नहीं आया सर। Confirm करने के लिए 'Haan' या रोकने के लिए 'Cancel' बोलें।"
                LanguageStyle.ENGLISH -> "I didn't catch that, sir. Please say 'Yes' to confirm or 'Cancel' to stop."
            }
            is ConversationState.AwaitingContactChoice -> when (lang) {
                LanguageStyle.HINDI -> "कृपया सूची में से नंबर (जैसे 1 या 2) या पूरा नाम बताएं सर।"
                LanguageStyle.HINGLISH -> "कृपया बताएं किस contact को चुनना है (जैसे 1, 2 या पूरा नाम)।"
                LanguageStyle.ENGLISH -> "Please tell me which contact number (like 1 or 2) or full name you meant, sir."
            }
            is ConversationState.AwaitingMessageBody -> when (lang) {
                LanguageStyle.HINDI -> "संदेश समझ नहीं आया सर। कृपया संदेश दोबारा बोलें या 'रद्द करो' कहें।"
                LanguageStyle.HINGLISH -> "${state.contactName} को भेजने वाला message दोबारा बोलिए सर, या 'Cancel' कहें।"
                LanguageStyle.ENGLISH -> "Please repeat the message for ${state.contactName}, sir, or say 'Cancel'."
            }
            is ConversationState.AwaitingRecipient -> askRecipient(state.actionKind, lang)
            is ConversationState.AwaitingSearchQuery -> askSearchQuery(state.appQuery, lang)
            ConversationState.Idle -> unrecognized(lang, variationIndex)
        }
    }

    fun unrecognized(lang: LanguageStyle, variationIndex: Int): String = when (lang) {
        LanguageStyle.HINDI -> if (variationIndex % 2 == 0) {
            "माफ़ कीजिए सर, मैं यह समझ नहीं पाया। आप कह सकते हैं: 'YouTube खोलो', 'बैटरी कितनी है', या 'सूरज को कॉल करो'।"
        } else {
            "क्षमा करें सर, कृपया दोबारा कहें। जैसे 'WhatsApp खोलो', 'मौसम बताओ', या 'स्क्रीनशॉट लो'।"
        }
        LanguageStyle.HINGLISH -> if (variationIndex % 2 == 0) {
            "समझ नहीं आया सर। आप बोल सकते हैं: 'YouTube kholo', 'Suraj ko call karo', 'Battery kitni hai', या 'WhatsApp message bhejo'।"
        } else {
            "Sorry सर, कृपया थोड़ा साफ़ बोलिए। जैसे 'WhatsApp kholo', 'Weather batao', या 'Volume badhao'।"
        }
        LanguageStyle.ENGLISH -> if (variationIndex % 2 == 0) {
            "Sorry sir, I didn't catch that. Try saying 'Open YouTube', 'Check battery', or 'Message Suraj'."
        } else {
            "I'm not sure what you meant, sir. You can say 'Call Suraj', 'What's the weather', or 'Open Wi-Fi settings'."
        }
    }
}
