package com.voicemobile.controller.voice

import java.util.Locale

enum class VoiceErrorCategory(val displayLabel: String) {
    PERMISSION("Permission"),
    UNAVAILABLE("Service Unavailable"),
    NETWORK("Network / Internet"),
    TIMEOUT("Speech Timeout"),
    NO_MATCH("Unrecognized Speech"),
    CLIENT_RESET("Speech Client Reset"),
    BUSY("Recognizer Busy"),
    AUDIO("Microphone Audio"),
    LANGUAGE("Language Pack"),
    SERVER("Speech Server"),
    EMPTY_RESULT("Empty Transcript"),
    OTHER("Speech Error")
}

data class VoiceErrorReport(
    val category: VoiceErrorCategory,
    val errorCode: Int,
    val title: String,
    val message: String,
    val suggestion: String,
    val isFatal: Boolean = false
)

/**
 * Pure-Kotlin state machine & error classifier governing J.A.R.V.I.S. speech
 * session lifecycles, anti-loop recovery limits, duplicate filtering, and
 * technical error deduplication.
 */
class VoiceSessionStateMachine(
    private val clock: () -> Long = System::currentTimeMillis
) {
    companion object {
        // Android SpeechRecognizer error constants (duplicated here so JVM tests run cleanly)
        const val ERR_NETWORK_TIMEOUT = 1
        const val ERR_NETWORK = 2
        const val ERR_AUDIO = 3
        const val ERR_SERVER = 4
        const val ERR_CLIENT = 5
        const val ERR_SPEECH_TIMEOUT = 6
        const val ERR_NO_MATCH = 7
        const val ERR_RECOGNIZER_BUSY = 8
        const val ERR_INSUFFICIENT_PERMISSIONS = 9
        const val ERR_TOO_MANY_REQUESTS = 10
        const val ERR_SERVER_DISCONNECTED = 11
        const val ERR_LANGUAGE_NOT_SUPPORTED = 12
        const val ERR_LANGUAGE_UNAVAILABLE = 13

        const val DOUBLE_TAP_GUARD_MS = 280L
        const val DUPLICATE_TRANSCRIPT_WINDOW_MS = 1600L
        const val DUPLICATE_ERROR_LOG_WINDOW_MS = 5000L
        const val MAX_CONSECUTIVE_CONTINUOUS_ERRORS = 4
        const val MAX_NETWORK_RETRIES = 2
    }

    var currentSessionToken: Long = 0L
        private set

    var consecutiveErrors: Int = 0
        private set

    var singleShotRecoveryUsed: Boolean = false
        private set

    var minimalFallbackPreferred: Boolean = false

    private var lastStartRequestAtMs: Long = 0L
    private var lastTranscript: String = ""
    private var lastTranscriptAtMs: Long = 0L
    private var lastErrorCategory: VoiceErrorCategory? = null
    private var lastErrorCode: Int = Int.MIN_VALUE
    private var lastErrorLoggedAtMs: Long = 0L

    fun beginUserStartAttempt(): Long? {
        val now = clock()
        if ((now - lastStartRequestAtMs) < DOUBLE_TAP_GUARD_MS && currentSessionToken > 0L) {
            return null
        }
        lastStartRequestAtMs = now
        singleShotRecoveryUsed = false
        currentSessionToken += 1L
        return currentSessionToken
    }

    fun beginInternalRestart(): Long {
        lastStartRequestAtMs = clock()
        currentSessionToken += 1L
        return currentSessionToken
    }

    fun invalidateSession() {
        currentSessionToken += 1L
    }

    fun isTokenActive(token: Long): Boolean = token == currentSessionToken && token > 0L

    fun onReadyForSpeech() {
        consecutiveErrors = 0
    }

    fun onSuccessfulResult() {
        consecutiveErrors = 0
        singleShotRecoveryUsed = false
    }

    /**
     * Checks if [transcript] is valid and not a duplicate echo within [DUPLICATE_TRANSCRIPT_WINDOW_MS].
     * Returns true ONLY if it should be accepted and forwarded to command parsing/AI.
     */
    fun acceptTranscript(transcript: String): Boolean {
        val cleaned = transcript.trim()
        if (cleaned.isEmpty()) return false
        val now = clock()
        if (cleaned.equals(lastTranscript, ignoreCase = true) &&
            (now - lastTranscriptAtMs) < DUPLICATE_TRANSCRIPT_WINDOW_MS
        ) {
            return false
        }
        lastTranscript = cleaned
        lastTranscriptAtMs = now
        return true
    }

    fun canAutoRecoverSingleShot(category: VoiceErrorCategory): Boolean {
        if (singleShotRecoveryUsed) return false
        return when (category) {
            VoiceErrorCategory.CLIENT_RESET,
            VoiceErrorCategory.BUSY,
            VoiceErrorCategory.LANGUAGE -> {
                singleShotRecoveryUsed = true
                minimalFallbackPreferred = true
                true
            }
            else -> false
        }
    }

    /**
     * Computes safe restart backoff in milliseconds for continuous hands-free mode,
     * or returns `null` to prevent infinite loops on fatal/offline/excessive failures.
     */
    fun nextContinuousRestartDelayMs(
        category: VoiceErrorCategory,
        isOnline: Boolean
    ): Long? {
        consecutiveErrors += 1
        if (category == VoiceErrorCategory.PERMISSION || category == VoiceErrorCategory.UNAVAILABLE) {
            return null
        }
        if (category == VoiceErrorCategory.NETWORK) {
            if (!isOnline || consecutiveErrors > MAX_NETWORK_RETRIES) {
                return null
            }
            return 1600L * consecutiveErrors
        }
        if (consecutiveErrors > MAX_CONSECUTIVE_CONTINUOUS_ERRORS) {
            return null
        }
        return when (category) {
            VoiceErrorCategory.BUSY, VoiceErrorCategory.CLIENT_RESET -> 1100L + (consecutiveErrors * 450L)
            VoiceErrorCategory.NO_MATCH, VoiceErrorCategory.TIMEOUT -> 1400L + (consecutiveErrors * 300L)
            VoiceErrorCategory.AUDIO -> 1500L
            else -> 1200L + (consecutiveErrors * 400L)
        }
    }

    fun shouldRecordTechnicalError(category: VoiceErrorCategory, errorCode: Int): Boolean {
        val now = clock()
        if (lastErrorCategory == category &&
            lastErrorCode == errorCode &&
            (now - lastErrorLoggedAtMs) < DUPLICATE_ERROR_LOG_WINDOW_MS
        ) {
            return false
        }
        lastErrorCategory = category
        lastErrorCode = errorCode
        lastErrorLoggedAtMs = now
        return true
    }

    fun selectRecognitionTag(language: VoiceLanguage, minimalFallback: Boolean): String {
        if (minimalFallback) {
            return when (language) {
                VoiceLanguage.HINDI -> "hi-IN"
                VoiceLanguage.ENGLISH_IN, VoiceLanguage.AUTO_DETECT, VoiceLanguage.HINGLISH -> "en-IN"
                VoiceLanguage.ENGLISH_US -> "en-US"
            }
        }
        return language.speechTag
    }

    fun buildEmptyResultReport(): VoiceErrorReport = VoiceErrorReport(
        category = VoiceErrorCategory.EMPTY_RESULT,
        errorCode = -1,
        title = "Empty Voice Input",
        message = "कोई स्पष्ट शब्द पहचान में नहीं आए, कृपया माइक के पास साफ बोलें।",
        suggestion = "Tap the mic and speak a clear Hindi, English, or Hinglish command.",
        isFatal = false
    )

    fun buildPermissionDeniedReport(): VoiceErrorReport = VoiceErrorReport(
        category = VoiceErrorCategory.PERMISSION,
        errorCode = ERR_INSUFFICIENT_PERMISSIONS,
        title = "Microphone Permission Needed",
        message = "माइक्रोफ़ोन की अनुमति (RECORD_AUDIO) नहीं मिली है। कृपया अनुमति दें।",
        suggestion = "Grant Microphone permission in the prompt or Android App Settings.",
        isFatal = true
    )

    fun buildServiceUnavailableReport(): VoiceErrorReport = VoiceErrorReport(
        category = VoiceErrorCategory.UNAVAILABLE,
        errorCode = -2,
        title = "Speech Service Unavailable",
        message = "इस डिवाइस में Android Speech Recognition सेवा उपलब्ध या सक्षम नहीं है।",
        suggestion = "Install or enable 'Speech Services by Google' / Google App in Android Settings.",
        isFatal = true
    )

    fun classifySpeechError(errorCode: Int, isOnline: Boolean): VoiceErrorReport {
        return when (errorCode) {
            ERR_INSUFFICIENT_PERMISSIONS -> buildPermissionDeniedReport()
            ERR_AUDIO -> VoiceErrorReport(
                category = VoiceErrorCategory.AUDIO,
                errorCode = errorCode,
                title = "Microphone Audio Error",
                message = "माइक्रोफ़ोन ऑडियो कैप्चर नहीं हो सका — हो सकता है कोई दूसरा ऐप माइक उपयोग कर रहा हो।",
                suggestion = "Close any call/recorder app using the mic and tap Mic again.",
                isFatal = false
            )
            ERR_CLIENT, ERR_SERVER_DISCONNECTED -> VoiceErrorReport(
                category = VoiceErrorCategory.CLIENT_RESET,
                errorCode = errorCode,
                title = "Speech Client Reset",
                message = "स्पीच इंजन कनेक्शन रीसेट हो गया था। अगला कमांड देने के लिए माइक दोबारा टैप करें।",
                suggestion = "Wait a moment and tap Mic again, or switch Voice Language if the issue persists.",
                isFatal = false
            )
            ERR_NETWORK, ERR_NETWORK_TIMEOUT -> if (!isOnline) {
                VoiceErrorReport(
                    category = VoiceErrorCategory.NETWORK,
                    errorCode = errorCode,
                    title = "Internet Disconnected",
                    message = "इंटरनेट बंद है: वॉइस पहचान के लिए इंटरनेट कनेक्शन या ऑफलाइन Hindi/English पैक आवश्यक है।",
                    suggestion = "Reconnect Wi-Fi / Mobile Data or install Google offline speech packs in Android Settings.",
                    isFatal = false
                )
            } else {
                VoiceErrorReport(
                    category = VoiceErrorCategory.NETWORK,
                    errorCode = errorCode,
                    title = "Speech Network Timeout",
                    message = "स्पीच सर्वर से जवाब आने में समय लगा (Network timeout)। कृपया दोबारा प्रयास करें।",
                    suggestion = "Check signal strength and tap Mic again.",
                    isFatal = false
                )
            }
            ERR_NO_MATCH -> VoiceErrorReport(
                category = VoiceErrorCategory.NO_MATCH,
                errorCode = errorCode,
                title = "Speech Not Matched",
                message = "आवाज़ स्पष्ट समझ नहीं आई। कृपया शांत वातावरण में फिर बोलें।",
                suggestion = "Speak clearly in Hindi, English, or Hinglish after the listening beep.",
                isFatal = false
            )
            ERR_SPEECH_TIMEOUT -> VoiceErrorReport(
                category = VoiceErrorCategory.TIMEOUT,
                errorCode = errorCode,
                title = "Listening Timeout",
                message = "माइक सक्रिय था लेकिन कोई आवाज़ सुनाई नहीं दी (Timeout)।",
                suggestion = "Tap the mic and start speaking within 2-3 seconds.",
                isFatal = false
            )
            ERR_RECOGNIZER_BUSY, ERR_TOO_MANY_REQUESTS -> VoiceErrorReport(
                category = VoiceErrorCategory.BUSY,
                errorCode = errorCode,
                title = "Speech Recognizer Busy",
                message = "पिछला वॉइस सेशन बंद हो रहा था, कृपया 1 सेकंड बाद दोबारा बोलें।",
                suggestion = "Avoid double-tapping the mic; tap once cleanly.",
                isFatal = false
            )
            ERR_SERVER -> VoiceErrorReport(
                category = VoiceErrorCategory.SERVER,
                errorCode = errorCode,
                title = "Speech Server Unavailable",
                message = if (!isOnline) {
                    "ऑफ़लाइन मोड में Google Speech सर्वर उपलब्ध नहीं है।"
                } else {
                    "स्पीच सर्वर अस्थायी रूप से अनुपलब्ध है, कृपया कुछ सेकंड में पुनः प्रयास करें।"
                },
                suggestion = "Check internet connectivity or Google Speech Services.",
                isFatal = false
            )
            ERR_LANGUAGE_NOT_SUPPORTED, ERR_LANGUAGE_UNAVAILABLE -> VoiceErrorReport(
                category = VoiceErrorCategory.LANGUAGE,
                errorCode = errorCode,
                title = "Language Pack Issue",
                message = "चयनित भाषा पैक (${Locale.getDefault().displayLanguage}) अभी ऑफलाइन/ऑनलाइन उपलब्ध नहीं है।",
                suggestion = "Switch between Auto, Hinglish, Hindi, or English in Settings, or download offline voice pack.",
                isFatal = false
            )
            else -> VoiceErrorReport(
                category = VoiceErrorCategory.OTHER,
                errorCode = errorCode,
                title = "Speech Error ($errorCode)",
                message = "वॉइस पहचानने में तकनीकी समस्या आई (Code $errorCode), कृपया फिर कोशिश करें।",
                suggestion = "Tap Mic again or inspect Diagnostics HUD.",
                isFatal = false
            )
        }
    }
}
