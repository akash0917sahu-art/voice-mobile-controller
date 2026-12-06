package com.voicemobile.controller.domain.model

/**
 * Generates natural, polite, non-robotic JARVIS responses in Hindi, Hinglish, and English.
 * Hinglish uses Devanagari Hindi combined with natural English tech terms (e.g., WhatsApp,
 * message, call) so Android Hindi/Indian TTS pronounces every word smoothly.
 */
object JarvisResponses {

    fun openingApp(appLabel: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "मैं $appLabel खोल रहा हूँ।"
        LanguageStyle.ENGLISH -> "Opening $appLabel, sir."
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
            "Right away, sir. Opening $contactName's WhatsApp chat."
    }

    fun askMessageBody(contactName: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI -> "जी सर, $contactName को क्या संदेश भेजना है?"
        LanguageStyle.HINGLISH -> "जी सर, $contactName को क्या message भेजना है?"
        LanguageStyle.ENGLISH -> "Yes sir, what message would you like to send to $contactName?"
    }

    fun messageReadyConfirm(contactName: String, message: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI ->
            "जी सर, $contactName के लिए आपका संदेश तैयार है: \"$message\"। क्या मैं इसे भेज दूँ?"
        LanguageStyle.HINGLISH ->
            "जी सर, $contactName के लिए आपका मैसेज तैयार है। क्या मैं इसे भेज दूँ?"
        LanguageStyle.ENGLISH ->
            "Your message for $contactName is ready: \"$message\". Should I send it?"
    }

    fun messagePreparedOnly(contactName: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI ->
            "संदेश तैयार हो गया है, लेकिन मैं भेजने की पुष्टि नहीं कर सका। कृपया WhatsApp में Send दबाएँ।"
        LanguageStyle.HINGLISH ->
            "मैसेज तैयार हो गया है, लेकिन मैं auto-send की पुष्टि नहीं कर पाया। कृपया WhatsApp में Send बटन दबाएँ।"
        LanguageStyle.ENGLISH ->
            "The message for $contactName is drafted, but I could not verify automatic sending. Please tap Send in WhatsApp."
    }

    fun messageSentVerified(contactName: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI ->
            "जी सर, आपका संदेश $contactName को सफलतापूर्वक भेज दिया गया है। आप WhatsApp में जाकर देख सकते हैं।"
        LanguageStyle.HINGLISH ->
            "जी सर, आपका मैसेज $contactName को भेज दिया गया है। आप WhatsApp में जाकर देख सकते हैं।"
        LanguageStyle.ENGLISH ->
            "Done, sir. Your message has been sent to $contactName. You can check it in WhatsApp."
    }

    fun contactFoundConfirmCall(contactName: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI, LanguageStyle.HINGLISH ->
            "जी सर, $contactName का कॉन्टैक्ट मिल गया है। क्या मैं कॉल लगाऊँ?"
        LanguageStyle.ENGLISH ->
            "Yes sir, I found $contactName in your contacts. Should I place the call?"
    }

    fun initiatingCall(contactName: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI, LanguageStyle.HINGLISH ->
            "जी सर, $contactName को कॉल लगाया जा रहा है।"
        LanguageStyle.ENGLISH ->
            "Placing the call to $contactName now, sir."
    }

    fun openedDialerOnly(contactName: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI, LanguageStyle.HINGLISH ->
            "जी सर, $contactName का नंबर डायलर में खोल दिया है। कॉल लगाने के लिए Call बटन दबाएँ।"
        LanguageStyle.ENGLISH ->
            "I opened the dialer with $contactName's number. Please tap Call, or grant Phone permission for direct calling."
    }

    fun contactNotFound(query: String, lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI -> "कॉन्टैक्ट नहीं मिला: \"$query\"।"
        LanguageStyle.HINGLISH -> "\"$query\" का कॉन्टैक्ट नहीं मिला सर।"
        LanguageStyle.ENGLISH -> "Contact not found for \"$query\", sir."
    }

    fun contactsPermissionNeeded(lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI -> "कृपया पहले कॉन्टैक्ट्स की अनुमति दें।"
        LanguageStyle.HINGLISH -> "कृपया पहले Contacts permission allow करें सर।"
        LanguageStyle.ENGLISH -> "Please grant Contacts permission first so I can look up contacts."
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

    fun unrecognized(lang: LanguageStyle, variationIndex: Int): String = when (lang) {
        LanguageStyle.HINDI -> if (variationIndex % 2 == 0) {
            "माफ़ कीजिए सर, मैं यह समझ नहीं पाया। कृपया दोबारा कहें।"
        } else {
            "क्षमा करें सर, कृपया अपना निर्देश फिर से स्पष्ट करें।"
        }
        LanguageStyle.HINGLISH -> if (variationIndex % 2 == 0) {
            "Sorry सर, मैं ये समझ नहीं पाया। कृपया दोबारा बोलिए।"
        } else {
            "माफ़ कीजिए सर, कृपया command फिर से बोलिए।"
        }
        LanguageStyle.ENGLISH -> if (variationIndex % 2 == 0) {
            "Sorry sir, I didn't catch that. Could you please repeat?"
        } else {
            "I'm not sure what you meant, sir. Please try rephrasing."
        }
    }

    fun helpOverview(lang: LanguageStyle): String = when (lang) {
        LanguageStyle.HINDI ->
            "आप मुझे कॉल करने, व्हाट्सएप संदेश भेजने, ऐप खोलने, स्क्रॉल करने, वॉल्यूम या टॉर्च बदलने, और मौसम या समय पूछने के लिए कह सकते हैं।"
        LanguageStyle.HINGLISH ->
            "आप मुझसे call, WhatsApp message, apps खोलने, scroll, volume, torch, weather या time के लिए बोल सकते हैं।"
        LanguageStyle.ENGLISH ->
            "You can ask me to call contacts, send WhatsApp messages, open apps, scroll or tap on screen, adjust volume or torch, and check weather or time."
    }
}
