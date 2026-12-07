package com.voicemobile.controller.executor

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.voicemobile.controller.domain.model.BrightnessAction
import com.voicemobile.controller.domain.model.MediaAction
import com.voicemobile.controller.domain.model.NavigationTarget
import com.voicemobile.controller.data.ContactResolver
import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.AssistantGateway
import com.voicemobile.controller.domain.model.JarvisResponses
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.SettingsSection
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.model.VolumeAction
import com.voicemobile.controller.domain.parser.AppNameMatcher
import com.voicemobile.controller.domain.parser.ContactEntry
import com.voicemobile.controller.domain.parser.LaunchableAppInfo
import com.voicemobile.controller.domain.parser.NotificationSummarizer
import com.voicemobile.controller.service.AccessibilityBridge
import com.voicemobile.controller.service.NotificationBridge
import kotlinx.coroutines.delay
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DeviceActionExecutor(
    context: Context,
    private val privilegedBridge: PrivilegedCommandBridge = PrivilegedCommandBridge(),
    private val contactResolver: ContactResolver = ContactResolver(context),
    private val weatherService: WeatherService = WeatherService(context),
    val callStateMonitor: CallStateMonitor = CallStateMonitor(context)
) : AssistantGateway {

    private val appContext = context.applicationContext
    private val packageManager = appContext.packageManager
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    @Volatile
    private var isTorchOn = false

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            isTorchOn = enabled
        }
    }

    init {
        try {
            cameraManager.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
        } catch (_: Exception) {
        }
        callStateMonitor.startMonitoring()
    }

    fun release() {
        try {
            cameraManager.unregisterTorchCallback(torchCallback)
        } catch (_: Exception) {
        }
        callStateMonitor.stopMonitoring()
    }

    override fun hasContactsPermission(): Boolean = contactResolver.hasContactsPermission()

    override fun hasCallPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    override fun isAccessibilityEnabled(): Boolean = AccessibilityBridge.getService() != null

    private fun isProcessInForeground(): Boolean {
        return try {
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return true
            val pkg = appContext.packageName
            val procs = am.runningAppProcesses ?: return true
            procs.any {
                it.processName == pkg &&
                    it.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
            }
        } catch (_: Exception) {
            true
        }
    }

    /**
     * Safely launches an external Activity with:
     * 1) Resolve check so unsupported intents fail loudly instead of crashing or lying.
     * 2) Android 10+ Background Activity Launch (BAL) protection: routes via connected
     *    AccessibilityService when available, or fails honestly with permission guidance
     *    if Android would silently drop a background startActivity.
     * Returns null on launch dispatch, or a localized error message if launch failed/blocked.
     */
    private fun startExternalActivitySafe(
        intent: Intent,
        lang: LanguageStyle
    ): String? {
        if (intent.resolveActivity(packageManager) == null) {
            return when (lang) {
                LanguageStyle.HINDI -> "इस कार्य के लिए डिवाइस पर कोई उपयुक्त ऐप उपलब्ध नहीं है सर।"
                LanguageStyle.HINGLISH -> "इस action के लिए phone में कोई supported app नहीं मिला सर।"
                LanguageStyle.ENGLISH -> "No installed app is available to handle this action, sir."
            }
        }

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val accessibilityService = AccessibilityBridge.getService()
        val hasOverlay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(appContext)
        } else {
            true
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            accessibilityService == null &&
            !hasOverlay &&
            !isProcessInForeground()
        ) {
            return when (lang) {
                LanguageStyle.HINDI ->
                    "बैकग्राउंड से स्क्रीन या ऐप खोलना Android द्वारा रोका गया है। कृपया Accessibility Service या Display over other apps चालू करें, या JARVIS ऐप सामने रखकर कमांड दें।"
                LanguageStyle.HINGLISH ->
                    "Background से app/screen खोलना Android ने रोका है। Please Accessibility Service या 'Display over other apps' चालू करें, या JARVIS app खोलकर बोलें।"
                LanguageStyle.ENGLISH ->
                    "Android blocked background launch. Enable Accessibility Service or 'Display over other apps', or give the command with JARVIS open."
            }
        }

        return try {
            val launchContext: Context = accessibilityService ?: appContext
            launchContext.startActivity(intent)
            null
        } catch (e: Exception) {
            when (lang) {
                LanguageStyle.HINDI -> "ऐप या स्क्रीन खोलने में समस्या आई: ${e.message ?: "त्रुटि"}।"
                LanguageStyle.HINGLISH -> "Action launch करने में problem आई: ${e.message ?: "error"}।"
                LanguageStyle.ENGLISH -> "Failed to launch action: ${e.message ?: "error"}"
            }
        }
    }

    override suspend fun findContact(query: String): ContactEntry? = contactResolver.findContact(query)

    override suspend fun findMatchingContacts(query: String): List<ContactEntry> =
        contactResolver.findContacts(query)

    fun isInternetAvailable(): Boolean = weatherService.isInternetAvailable()

    override fun isWhatsAppInstalled(): Boolean {
        return isPackageInstalled("com.whatsapp") || isPackageInstalled("com.whatsapp.w4b")
    }

    fun isYouTubeInstalled(): Boolean = isPackageInstalled("com.google.android.youtube")

    fun isMapsInstalled(): Boolean = isPackageInstalled("com.google.android.apps.maps")

    fun isChromeInstalled(): Boolean = isPackageInstalled("com.android.chrome")

    fun isWriteSettingsGranted(): Boolean = Settings.System.canWrite(appContext)

    fun isNotificationAccessEnabled(): Boolean =
        NotificationBridge.isEnabledInSystemSettings(appContext)

    override fun readNotifications(filterApp: String?, lang: LanguageStyle): ActionResult {
        if (!isNotificationAccessEnabled()) {
            val msg = when (lang) {
                LanguageStyle.HINDI ->
                    "नोटिफिकेशन पढ़ने के लिए कृपया Settings में 'JARVIS Notification Reader' की Notification Access अनुमति चालू करें।"
                LanguageStyle.HINGLISH ->
                    "Notifications पढ़ने के लिए Notification Access permission ऑन करें। Permission कार्ड से Enable दबाएँ।"
                LanguageStyle.ENGLISH ->
                    "Notification Access is not enabled yet. Please grant it from the Permissions card."
            }
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }
        val items = NotificationBridge.recentNotifications.value
        return NotificationSummarizer.summarize(items, filterApp, lang)
    }

    override fun readCurrentScreen(lang: LanguageStyle): ActionResult {
        val service = AccessibilityBridge.getService()
            ?: return ActionResult(
                success = false,
                message = "Accessibility Service is required to read visible screen content.",
                spokenFeedback = JarvisResponses.accessibilityPermissionNeeded(lang),
                detectedLanguage = lang,
                verifiedCompletion = false
            )
        return service.readScreenSummary(lang)
    }

    override fun getDeviceInfo(lang: LanguageStyle): ActionResult {
        val model = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
        val androidVer = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"

        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val availRamGb = String.format(Locale.US, "%.1f", memInfo.availMem / (1024.0 * 1024.0 * 1024.0))
        val totalRamGb = String.format(Locale.US, "%.1f", memInfo.totalMem / (1024.0 * 1024.0 * 1024.0))

        val stat = StatFs(Environment.getDataDirectory().path)
        val freeStorageGb = String.format(Locale.US, "%.1f", stat.availableBytes / (1024.0 * 1024.0 * 1024.0))

        val spoken = when (lang) {
            LanguageStyle.HINDI ->
                "सर, आपका डिवाइस $model है, सिस्टम $androidVer है, $availRamGb GB खाली रैम और $freeStorageGb GB खाली स्टोरेज उपलब्ध है।"
            LanguageStyle.HINGLISH ->
                "सर, यह $model है ($androidVer)। अभी ${availRamGb}/${totalRamGb} GB RAM खाली है और $freeStorageGb GB storage उपलब्ध है।"
            LanguageStyle.ENGLISH ->
                "Device: $model running $androidVer. Available RAM: $availRamGb of $totalRamGb GB. Free internal storage: $freeStorageGb GB."
        }
        return ActionResult(
            success = true,
            message = "$model • $androidVer • RAM $availRamGb/$totalRamGb GB • Free $freeStorageGb GB",
            spokenFeedback = spoken,
            detectedLanguage = lang,
            verifiedCompletion = true
        )
    }

    override fun composeSms(
        phoneNumber: String,
        contactName: String,
        message: String?,
        lang: LanguageStyle
    ): ActionResult {
        val digits = ContactResolver.normalizeDigits(phoneNumber)
        if (digits.isEmpty()) {
            return ActionResult(false, "Invalid phone number for SMS.", detectedLanguage = lang, verifiedCompletion = false)
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(digits)}")).apply {
            if (!message.isNullOrBlank()) {
                putExtra("sms_body", message)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchErr = startExternalActivitySafe(intent, lang)
        if (launchErr != null) {
            return ActionResult(false, launchErr, launchErr, detectedLanguage = lang, verifiedCompletion = false)
        }
        val msg = when (lang) {
            LanguageStyle.HINDI -> "जी सर, $contactName के लिए SMS ऐप में ड्राफ्ट तैयार कर दिया है। कृपया Send दबाएँ।"
            LanguageStyle.HINGLISH -> "जी सर, $contactName के लिए SMS app में message prefill कर दिया है। Send बटन दबाएँ।"
            LanguageStyle.ENGLISH -> "Opened Messages draft for $contactName, sir. Tap Send in your messaging app."
        }
        return ActionResult(true, "Opened SMS draft for $contactName", msg, lang, verifiedCompletion = true)
    }

    override fun composeEmail(
        recipient: String,
        subject: String?,
        body: String?,
        lang: LanguageStyle
    ): ActionResult {
        val cleanRecipient = recipient.trim()
        val emailList = if (cleanRecipient.contains("@")) arrayOf(cleanRecipient) else emptyArray()
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            if (emailList.isNotEmpty()) putExtra(Intent.EXTRA_EMAIL, emailList)
            if (!subject.isNullOrBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
            if (!body.isNullOrBlank()) putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchErr = startExternalActivitySafe(intent, lang)
        if (launchErr != null) {
            return ActionResult(false, launchErr, launchErr, detectedLanguage = lang, verifiedCompletion = false)
        }
        val msg = when (lang) {
            LanguageStyle.HINDI -> "जी सर, ईमेल ड्राफ्ट तैयार करके आपका ईमेल ऐप खोल दिया है।"
            LanguageStyle.HINGLISH -> "जी सर, email draft तैयार करके Gmail/Email app खोल दिया है।"
            LanguageStyle.ENGLISH -> "Opened email composer draft, sir."
        }
        return ActionResult(true, "Opened email composer draft", msg, lang, verifiedCompletion = true)
    }

    override fun openWhatsAppChat(phoneNumber: String, draftText: String?): ActionResult {
        val defaultCountry = contactResolver.detectDefaultCountryDialCode()
        val waDigits = ContactResolver.toWhatsAppDigits(phoneNumber, defaultCountry)
        if (waDigits.isEmpty()) {
            return ActionResult(
                success = false,
                message = "Invalid phone number for WhatsApp.",
                spokenFeedback = "WhatsApp के लिए सही फोन नंबर नहीं मिला सर।",
                verifiedCompletion = false
            )
        }

        val url = buildString {
            append("https://api.whatsapp.com/send?phone=").append(waDigits)
            if (!draftText.isNullOrBlank()) {
                append("&text=").append(URLEncoder.encode(draftText, "UTF-8"))
            }
        }

        val targetPkg = when {
            isPackageInstalled("com.whatsapp") -> "com.whatsapp"
            isPackageInstalled("com.whatsapp.w4b") -> "com.whatsapp.w4b"
            else -> null
        }

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (targetPkg != null) {
                setPackage(targetPkg)
            }
        }

        val launchErr = startExternalActivitySafe(intent, LanguageStyle.HINGLISH)
        return if (launchErr == null) {
            ActionResult(
                success = true,
                message = "Opened WhatsApp chat for $waDigits",
                verifiedCompletion = true
            )
        } else {
            ActionResult(
                success = false,
                message = launchErr,
                spokenFeedback = launchErr,
                verifiedCompletion = false
            )
        }
    }

    override suspend fun prepareWhatsAppDraft(draftText: String): Boolean {
        val service = AccessibilityBridge.getService() ?: return false
        repeat(16) {
            if (service.isWhatsAppInForeground()) {
                if (service.isWhatsAppDraftStillPresent(draftText) ||
                    service.prepareWhatsAppDraft(draftText)
                ) {
                    return true
                }
            }
            delay(250L)
        }
        return false
    }

    override suspend fun sendWhatsAppAndVerify(expectedDraft: String): Boolean {
        val service = AccessibilityBridge.getService() ?: return false
        if (!service.isWhatsAppInForeground()) {
            delay(300L)
            if (!service.isWhatsAppInForeground()) return false
        }
        val clicked = service.clickWhatsAppSend()
        if (!clicked) return false

        // Wait briefly and verify the message actually left the input composer
        delay(500L)
        return !service.isWhatsAppDraftStillPresent(expectedDraft)
    }

    override fun placeCall(
        phoneNumber: String,
        contactName: String,
        lang: LanguageStyle
    ): ActionResult {
        val digits = ContactResolver.normalizeDigits(phoneNumber)
        if (digits.isEmpty()) {
            val err = when (lang) {
                LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "कॉल के लिए सही फोन नंबर नहीं मिला सर।"
                LanguageStyle.ENGLISH -> "Invalid phone number."
            }
            return ActionResult(false, err, err, detectedLanguage = lang, verifiedCompletion = false)
        }

        val hasPermission = hasCallPermission()
        val action = if (hasPermission) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:${Uri.encode(digits)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val launchErr = startExternalActivitySafe(intent, lang)
        if (launchErr != null) {
            return ActionResult(
                success = false,
                message = launchErr,
                spokenFeedback = launchErr,
                detectedLanguage = lang,
                verifiedCompletion = false
            )
        }

        return if (hasPermission) {
            // Report dialing initiated honestly — never claim recipient answered
            val spoken = JarvisResponses.initiatingCall(contactName, lang)
            ActionResult(
                success = true,
                message = "Call initiated to $contactName ($digits)",
                spokenFeedback = spoken,
                detectedLanguage = lang,
                verifiedCompletion = true
            )
        } else {
            val spoken = JarvisResponses.openedDialerOnly(contactName, lang)
            ActionResult(
                success = true,
                message = "Opened dialer for $contactName ($digits); CALL_PHONE permission not granted.",
                spokenFeedback = spoken,
                detectedLanguage = lang,
                verifiedCompletion = false
            )
        }
    }

    override suspend fun fetchWeather(cityQuery: String?, lang: LanguageStyle): ActionResult {
        return weatherService.fetchWeather(cityQuery, lang)
    }

    override fun getCurrentTime(lang: LanguageStyle): ActionResult {
        val formatted = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
        val spoken = JarvisResponses.currentTime(formatted, lang)
        return ActionResult(
            success = true,
            message = "Current time: $formatted",
            spokenFeedback = spoken,
            detectedLanguage = lang,
            verifiedCompletion = true
        )
    }

    override fun getBatteryStatus(lang: LanguageStyle): ActionResult {
        val batteryManager = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) {
            (level * 100) / scale
        } else {
            batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        }
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        if (percent < 0) {
            val err = when (lang) {
                LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "बैटरी स्तर पढ़ा नहीं जा सका।"
                LanguageStyle.ENGLISH -> "Unable to read battery level."
            }
            return ActionResult(false, err, err, lang, verifiedCompletion = false)
        }
        val spoken = JarvisResponses.batteryStatus(percent, isCharging, lang)
        return ActionResult(
            success = true,
            message = "Battery: $percent%" + if (isCharging) " (Charging)" else "",
            spokenFeedback = spoken,
            detectedLanguage = lang,
            verifiedCompletion = true
        )
    }

    override fun openContacts(lang: LanguageStyle): ActionResult {
        val intent = Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchErr = startExternalActivitySafe(intent, lang)
        return if (launchErr == null) {
            ActionResult(
                success = true,
                message = "Opened Contacts",
                spokenFeedback = JarvisResponses.openingApp("Contacts", lang),
                detectedLanguage = lang,
                verifiedCompletion = true
            )
        } else {
            ActionResult(false, launchErr, launchErr, detectedLanguage = lang, verifiedCompletion = false)
        }
    }

    override fun closeApp(appQuery: String?, lang: LanguageStyle): ActionResult {
        val service = AccessibilityBridge.getService()
            ?: return ActionResult(
                success = false,
                message = "Accessibility Service is required to return to Home / close active app.",
                spokenFeedback = JarvisResponses.accessibilityPermissionNeeded(lang),
                detectedLanguage = lang,
                verifiedCompletion = false
            )
        val foregroundPkg = service.getCurrentForegroundPackage()
        if (!appQuery.isNullOrBlank()) {
            val installed = queryLaunchableApps()
            val targetApp = AppNameMatcher.findBestMatch(appQuery, installed)
            if (targetApp != null && foregroundPkg != null && foregroundPkg != targetApp.packageName) {
                val msg = when (lang) {
                    LanguageStyle.HINDI ->
                        "${targetApp.label} अभी स्क्रीन पर खुला नहीं है सर।"
                    LanguageStyle.HINGLISH ->
                        "${targetApp.label} अभी foreground में open नहीं है सर।"
                    LanguageStyle.ENGLISH ->
                        "${targetApp.label} is not currently open in the foreground, sir."
                }
                return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
            }
        }

        val ok = service.performNavigation(NavigationTarget.HOME).success
        val targetLabel = appQuery ?: "active app"
        return if (ok) {
            val msg = when (lang) {
                LanguageStyle.HINDI ->
                    "$targetLabel को बैकग्राउंड में भेजकर होम स्क्रीन पर आ गया हूँ।"
                LanguageStyle.HINGLISH ->
                    "$targetLabel को background में भेजकर Home screen पर आ गया हूँ।"
                LanguageStyle.ENGLISH ->
                    "Moved $targetLabel to background and returned to Home screen."
            }
            ActionResult(true, msg, msg, lang, verifiedCompletion = true)
        } else {
            ActionResult(false, "Failed to exit active app.", detectedLanguage = lang, verifiedCompletion = false)
        }
    }

    override suspend fun searchInApp(appQuery: String?, query: String, lang: LanguageStyle): ActionResult {
        val appLower = appQuery?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")

        if (appLower.contains("youtube") || appLower.contains("यूट्यूब")) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return tryStartSearchIntent(intent, "YouTube", query, lang)
        }

        if (appLower.contains("play store") || appLower.contains("playstore")) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=$encoded")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return tryStartSearchIntent(intent, "Play Store", query, lang)
        }

        if (appLower.contains("chrome") || appLower.contains("google") || appLower.contains("browser") ||
            appLower.contains("internet") || appLower.contains("web") ||
            appLower.contains("गूगल") || appLower.contains("इंटरनेट")
        ) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return tryStartSearchIntent(intent, "Google", query, lang)
        }

        val service = AccessibilityBridge.getService()
        if (appQuery.isNullOrBlank() && service != null) {
            return performAccessibilitySearchWithWait(service, query, lang)
        }

        // Launch named app and automate its search box via Accessibility if available
        if (!appQuery.isNullOrBlank()) {
            val installed = queryLaunchableApps()
            val match = AppNameMatcher.findBestMatch(appQuery, installed)
            if (match != null && service != null) {
                val launch = packageManager.getLaunchIntentForPackage(match.packageName)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    service.startActivity(launch)
                    repeat(10) {
                        if (service.getCurrentForegroundPackage() == match.packageName) return@repeat
                        delay(200L)
                    }
                    val searchRes = performAccessibilitySearchWithWait(service, query, lang)
                    if (searchRes.success) return searchRes

                    val msg = when (lang) {
                        LanguageStyle.HINDI, LanguageStyle.HINGLISH ->
                            "जी सर, ${match.label} खोल दिया है, लेकिन अपने आप सर्च बॉक्स नहीं मिला। कृपया \"$query\" टाइप करें।"
                        LanguageStyle.ENGLISH ->
                            "Opened ${match.label}, but could not locate its search box automatically."
                    }
                    return ActionResult(true, msg, msg, lang, verifiedCompletion = false)
                }
            }
        }

        val webFallback = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return tryStartSearchIntent(webFallback, "Search", query, lang)
    }

    private suspend fun performAccessibilitySearchWithWait(
        service: com.voicemobile.controller.service.VoiceAccessibilityService,
        query: String,
        lang: LanguageStyle
    ): ActionResult {
        if (!service.hasEditableInput()) {
            service.tapSearchTrigger()
            repeat(10) {
                delay(150L)
                if (service.hasEditableInput()) return@repeat
            }
        }
        return service.enterSearchQuery(query).copy(detectedLanguage = lang)
    }

    private fun tryStartSearchIntent(
        intent: Intent,
        targetName: String,
        query: String,
        lang: LanguageStyle
    ): ActionResult {
        val launchErr = startExternalActivitySafe(intent, lang)
        return if (launchErr == null) {
            val msg = when (lang) {
                LanguageStyle.HINDI -> "जी सर, $targetName में \"$query\" खोज रहा हूँ।"
                LanguageStyle.HINGLISH -> "जी सर, $targetName पर \"$query\" search कर रहा हूँ।"
                LanguageStyle.ENGLISH -> "Searching $targetName for \"$query\", sir."
            }
            ActionResult(true, "Opened $targetName search for \"$query\"", msg, lang, verifiedCompletion = true)
        } else {
            ActionResult(false, launchErr, launchErr, detectedLanguage = lang, verifiedCompletion = false)
        }
    }

    override suspend fun executeDeviceCommand(
        command: VoiceCommand,
        lang: LanguageStyle,
        privilegedMode: PrivilegedBridgeMode
    ): ActionResult {
        return execute(command, privilegedMode, lang)
    }

    suspend fun execute(
        command: VoiceCommand,
        privilegedMode: PrivilegedBridgeMode = PrivilegedBridgeMode.DISABLED,
        lang: LanguageStyle = LanguageStyle.ENGLISH
    ): ActionResult {
        return when (command) {
            is VoiceCommand.OpenApp -> launchApp(command.appQuery, lang)
            is VoiceCommand.Navigate -> executeNavigation(command, privilegedMode, lang)
            is VoiceCommand.Scroll -> requireAccessibility(lang) { it.scroll(command.direction) }
            is VoiceCommand.TapTarget -> requireAccessibility(lang) { it.tapElementByText(command.targetText) }
            is VoiceCommand.TypeText -> requireAccessibility(lang) { it.typeText(command.text) }
            is VoiceCommand.Volume -> adjustVolume(command.action, command.levelPercent, lang)
            is VoiceCommand.Torch -> setTorch(command.enabled, lang)
            is VoiceCommand.OpenSettings -> openSettings(command.section, lang)
            VoiceCommand.GetDate -> getDateStatus(lang)
            is VoiceCommand.SetAlarm -> setAlarm(command.hour24, command.minute, command.label, lang)
            is VoiceCommand.SetTimer -> setTimer(command.durationSeconds, command.label, lang)
            is VoiceCommand.SetReminder -> setReminder(command.title, command.triggerTimeMillis, lang)
            is VoiceCommand.Brightness -> adjustBrightness(command.action, command.levelPercent, lang)
            is VoiceCommand.MediaControl -> controlMedia(command.action, lang)
            is VoiceCommand.NavigateMaps -> navigateMaps(command.destination, lang)
            VoiceCommand.StopListening -> ActionResult(
                success = true,
                message = "Listening stopped",
                spokenFeedback = when (lang) {
                    LanguageStyle.HINDI -> "ठीक है सर, मैं सुनना बंद कर रहा हूँ।"
                    LanguageStyle.HINGLISH -> "ठीक है सर, listening बंद कर रहा हूँ।"
                    LanguageStyle.ENGLISH -> "Listening stopped, sir."
                },
                detectedLanguage = lang
            )
            VoiceCommand.Help -> {
                val msg = JarvisResponses.helpOverview(lang)
                ActionResult(true, msg, msg, detectedLanguage = lang)
            }
            is VoiceCommand.Unknown -> ActionResult(
                success = false,
                message = if (command.rawText.isBlank()) "No speech detected." else "Unrecognized command: \"${command.rawText}\"",
                spokenFeedback = JarvisResponses.unrecognized(lang, 0),
                detectedLanguage = lang,
                verifiedCompletion = false
            )
            else -> ActionResult(false, "Unhandled command", detectedLanguage = lang, verifiedCompletion = false)
        }
    }

    private suspend fun executeNavigation(
        command: VoiceCommand.Navigate,
        privilegedMode: PrivilegedBridgeMode,
        lang: LanguageStyle
    ): ActionResult {
        val service = AccessibilityBridge.getService()
        if (service != null) {
            return service.performNavigation(command.target).copy(detectedLanguage = lang)
        }
        val fallback = privilegedBridge.tryNavigationFallback(privilegedMode, command.target)
        if (fallback != null) {
            return fallback.copy(detectedLanguage = lang)
        }
        val spoken = when (lang) {
            LanguageStyle.HINDI, LanguageStyle.HINGLISH ->
                "कृपया पहले Accessibility Service चालू करें सर।"
            LanguageStyle.ENGLISH ->
                "Please enable the Accessibility Service first, sir."
        }
        return ActionResult(
            success = false,
            message = "Accessibility Service is not enabled. Enable it to use navigation commands.",
            spokenFeedback = spoken,
            detectedLanguage = lang,
            verifiedCompletion = false
        )
    }

    private inline fun requireAccessibility(
        lang: LanguageStyle,
        block: (com.voicemobile.controller.service.VoiceAccessibilityService) -> ActionResult
    ): ActionResult {
        val service = AccessibilityBridge.getService()
            ?: return ActionResult(
                success = false,
                message = "Accessibility Service is not enabled. Enable it from the Permission card.",
                spokenFeedback = when (lang) {
                    LanguageStyle.HINDI, LanguageStyle.HINGLISH ->
                        "कृपया पहले Accessibility Service चालू करें सर।"
                    LanguageStyle.ENGLISH ->
                        "Please enable the Accessibility Service first, sir."
                },
                detectedLanguage = lang,
                verifiedCompletion = false
            )
        return block(service).copy(detectedLanguage = lang)
    }

    private suspend fun launchApp(appQuery: String, lang: LanguageStyle): ActionResult {
        val cleanQuery = appQuery.trim().lowercase(Locale.ROOT)
        val installedApps = queryLaunchableApps()
        val match = AppNameMatcher.findBestMatch(appQuery, installedApps)
        val fallbackPair = if (match == null) resolveDirectWellKnownApp(cleanQuery) else null

        if (match == null && fallbackPair == null) {
            // Special guaranteed system fallback for Settings
            if (cleanQuery in setOf("settings", "setting", "सेटिंग्स", "सेटिंग", "phone settings")) {
                return openSettings(SettingsSection.GENERAL, lang)
            }
            return ActionResult(
                success = false,
                message = "Could not find an installed app matching \"$appQuery\".",
                spokenFeedback = JarvisResponses.appNotFound(appQuery, lang),
                detectedLanguage = lang,
                verifiedCompletion = false
            )
        }

        val targetPackage = match?.packageName ?: fallbackPair!!.first
        val targetLabel = match?.label ?: fallbackPair!!.second

        val launchIntent = packageManager.getLaunchIntentForPackage(targetPackage)
            ?: if (targetPackage == "com.android.settings") {
                Intent(Settings.ACTION_SETTINGS)
            } else {
                null
            }
            ?: return ActionResult(
                success = false,
                message = "App \"$targetLabel\" cannot be launched.",
                spokenFeedback = JarvisResponses.appNotFound(targetLabel, lang),
                detectedLanguage = lang,
                verifiedCompletion = false
            )

        val launchErr = startExternalActivitySafe(launchIntent, lang)
        if (launchErr != null) {
            return ActionResult(
                success = false,
                message = "Failed to open $targetLabel: $launchErr",
                spokenFeedback = launchErr,
                detectedLanguage = lang,
                verifiedCompletion = false
            )
        }

        val service = AccessibilityBridge.getService()
        var verified = service == null
        if (service != null) {
            repeat(4) {
                val fg = service.getCurrentForegroundPackage()
                if (fg == targetPackage || (fg != null && fg != appContext.packageName)) {
                    verified = true
                    return@repeat
                }
                delay(120L)
            }
        }

        return ActionResult(
            success = true,
            message = "Opened $targetLabel ($targetPackage)",
            spokenFeedback = JarvisResponses.openingApp(targetLabel, lang),
            detectedLanguage = lang,
            verifiedCompletion = verified
        )
    }

    private fun resolveDirectWellKnownApp(normalizedQuery: String): Pair<String, String>? {
        val wellKnown = listOf(
            listOf("whatsapp", "whats app", "watsapp", "व्हाट्सएप", "वाट्सएप") to ("com.whatsapp" to "WhatsApp"),
            listOf("whatsapp business", "wa business") to ("com.whatsapp.w4b" to "WhatsApp Business"),
            listOf("youtube", "utube", "यूट्यूब") to ("com.google.android.youtube" to "YouTube"),
            listOf("chrome", "google chrome", "browser", "क्रोम") to ("com.android.chrome" to "Chrome"),
            listOf("settings", "setting", "सेटिंग्स", "सेटिंग") to ("com.android.settings" to "Settings"),
            listOf("maps", "google maps", "मैप्स", "गूगल मैप्स", "गूगल मैप") to ("com.google.android.apps.maps" to "Maps"),
            listOf("camera", "कैमरा") to ("com.android.camera" to "Camera")
        )
        for ((aliases, pkgPair) in wellKnown) {
            if (aliases.any { normalizedQuery == it || normalizedQuery.contains(it) }) {
                if (isPackageInstalled(pkgPair.first)) {
                    return pkgPair
                }
            }
        }
        return null
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun queryLaunchableApps(): List<LaunchableAppInfo> {
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                mainIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(mainIntent, 0)
        }

        return resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(packageManager)?.toString()?.trim().orEmpty()
            if (label.isEmpty()) null else LaunchableAppInfo(label = label, packageName = pkg)
        }.distinctBy { it.packageName }
    }

    private fun adjustVolume(
        action: VolumeAction,
        levelPercent: Int?,
        lang: LanguageStyle
    ): ActionResult {
        return try {
            when (action) {
                VolumeAction.UP -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_RAISE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    val spoken = when (lang) {
                        LanguageStyle.HINDI -> "जी सर, आवाज़ बढ़ा दी है।"
                        LanguageStyle.HINGLISH -> "जी सर, volume बढ़ा दिया है।"
                        LanguageStyle.ENGLISH -> "Volume increased, sir."
                    }
                    ActionResult(true, "Volume increased", spoken, detectedLanguage = lang)
                }
                VolumeAction.DOWN -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI
                    )
                    val spoken = when (lang) {
                        LanguageStyle.HINDI -> "जी सर, आवाज़ कम कर दी है।"
                        LanguageStyle.HINGLISH -> "जी सर, volume कम कर दिया है।"
                        LanguageStyle.ENGLISH -> "Volume decreased, sir."
                    }
                    ActionResult(true, "Volume decreased", spoken, detectedLanguage = lang)
                }
                VolumeAction.MUTE -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_MUTE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    val spoken = when (lang) {
                        LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "जी सर, आवाज़ म्यूट कर दी है।"
                        LanguageStyle.ENGLISH -> "Muted, sir."
                    }
                    ActionResult(true, "Media volume muted", spoken, detectedLanguage = lang)
                }
                VolumeAction.UNMUTE -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_UNMUTE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    val spoken = when (lang) {
                        LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "जी सर, आवाज़ वापस चालू कर दी है।"
                        LanguageStyle.ENGLISH -> "Unmuted, sir."
                    }
                    ActionResult(true, "Media volume unmuted", spoken, detectedLanguage = lang)
                }
                VolumeAction.MAX -> {
                    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    audioManager.setStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        max,
                        AudioManager.FLAG_SHOW_UI
                    )
                    val spoken = when (lang) {
                        LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "जी सर, volume फुल कर दिया है।"
                        LanguageStyle.ENGLISH -> "Volume set to maximum, sir."
                    }
                    ActionResult(true, "Volume set to maximum", spoken, detectedLanguage = lang, verifiedCompletion = true)
                }
                VolumeAction.SET -> {
                    val pct = (levelPercent ?: 50).coerceIn(0, 100)
                    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    val targetIdx = kotlin.math.round((pct / 100f) * max).toInt().coerceIn(0, max)
                    audioManager.setStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        targetIdx,
                        AudioManager.FLAG_SHOW_UI
                    )
                    val spoken = when (lang) {
                        LanguageStyle.HINDI -> "जी सर, वॉल्यूम $pct प्रतिशत कर दिया है।"
                        LanguageStyle.HINGLISH -> "जी सर, volume $pct% कर दिया है।"
                        LanguageStyle.ENGLISH -> "Volume set to $pct%, sir."
                    }
                    ActionResult(true, "Volume set to $pct%", spoken, detectedLanguage = lang, verifiedCompletion = true)
                }
            }
        } catch (_: SecurityException) {
            val err = when (lang) {
                LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "Do Not Disturb चालू होने के कारण आवाज़ नहीं बदली जा सकी सर।"
                LanguageStyle.ENGLISH -> "Cannot modify volume due to Do Not Disturb policy."
            }
            ActionResult(
                false,
                "Cannot modify volume due to Do Not Disturb policy.",
                spokenFeedback = err,
                detectedLanguage = lang,
                verifiedCompletion = false
            )
        }
    }

    private fun setTorch(enabled: Boolean?, lang: LanguageStyle): ActionResult {
        val cameraId = findTorchCameraId()
            ?: return ActionResult(
                success = false,
                message = "No camera flash unit found on this device.",
                spokenFeedback = when (lang) {
                    LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "इस फ़ोन में फ्लैशलाइट उपलब्ध नहीं है सर।"
                    LanguageStyle.ENGLISH -> "Flashlight is not available on this device."
                },
                detectedLanguage = lang,
                verifiedCompletion = false
            )

        val targetState = enabled ?: !isTorchOn
        return try {
            cameraManager.setTorchMode(cameraId, targetState)
            isTorchOn = targetState
            if (targetState) {
                ActionResult(
                    true,
                    "Flashlight turned ON",
                    when (lang) {
                        LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "जी सर, टॉर्च चालू कर दी है।"
                        LanguageStyle.ENGLISH -> "Flashlight turned on, sir."
                    },
                    detectedLanguage = lang,
                    verifiedCompletion = true
                )
            } else {
                ActionResult(
                    true,
                    "Flashlight turned OFF",
                    when (lang) {
                        LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "जी सर, टॉर्च बंद कर दी है।"
                        LanguageStyle.ENGLISH -> "Flashlight turned off, sir."
                    },
                    detectedLanguage = lang,
                    verifiedCompletion = true
                )
            }
        } catch (e: Exception) {
            val err = when (lang) {
                LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "टॉर्च चालू या बंद नहीं हो सकी। हो सकता है कैमरा कोई और ऐप इस्तेमाल कर रहा हो।"
                LanguageStyle.ENGLISH -> "Could not toggle flashlight. Camera may be in use by another app."
            }
            ActionResult(
                success = false,
                message = "Failed to toggle flashlight: ${e.message}",
                spokenFeedback = err,
                detectedLanguage = lang,
                verifiedCompletion = false
            )
        }
    }

    private fun findTorchCameraId(): String? {
        return try {
            val ids = cameraManager.cameraIdList
            ids.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: ids.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun openSettings(section: SettingsSection, lang: LanguageStyle): ActionResult {
        val action = when (section) {
            SettingsSection.WIFI -> Settings.ACTION_WIFI_SETTINGS
            SettingsSection.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
            SettingsSection.ACCESSIBILITY -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            SettingsSection.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS
            SettingsSection.SOUND -> Settings.ACTION_SOUND_SETTINGS
            SettingsSection.APPS -> Settings.ACTION_APPLICATION_SETTINGS
            SettingsSection.BATTERY_SAVER -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            SettingsSection.MOBILE_DATA -> Settings.ACTION_DATA_ROAMING_SETTINGS
            SettingsSection.GENERAL -> Settings.ACTION_SETTINGS
        }

        val intent = Intent(action).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchErr = startExternalActivitySafe(intent, lang)
        if (launchErr != null) {
            return ActionResult(false, launchErr, launchErr, detectedLanguage = lang, verifiedCompletion = false)
        }
        val label = section.name.lowercase().replace('_', ' ')
        val spoken = when (lang) {
            LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "जी सर, $label सेटिंग्स खोल रहा हूँ।"
            LanguageStyle.ENGLISH -> "Opening $label settings, sir."
        }
        return ActionResult(true, "Opened $label settings", spoken, detectedLanguage = lang, verifiedCompletion = true)
    }

    private fun getDateStatus(lang: LanguageStyle): ActionResult {
        val locale = if (lang == LanguageStyle.HINDI || lang == LanguageStyle.HINGLISH) {
            Locale("hi", "IN")
        } else {
            Locale.getDefault()
        }
        val formatted = SimpleDateFormat("EEEE, d MMMM yyyy", locale).format(Date())
        val spoken = JarvisResponses.currentDate(formatted, lang)
        return ActionResult(
            success = true,
            message = "Date: $formatted",
            spokenFeedback = spoken,
            detectedLanguage = lang,
            verifiedCompletion = true
        )
    }

    private fun setAlarm(hour24: Int, minute: Int, label: String?, lang: LanguageStyle): ActionResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour24)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label ?: "JARVIS Alarm")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchErr = startExternalActivitySafe(intent, lang)
        if (launchErr != null) {
            return ActionResult(false, launchErr, launchErr, detectedLanguage = lang, verifiedCompletion = false)
        }
        val timeStr = String.format(Locale.US, "%02d:%02d", hour24, minute)
        val msg = when (lang) {
            LanguageStyle.HINDI -> "जी सर, $timeStr का अलार्म सेट करने के लिए घड़ी खोल दी है।"
            LanguageStyle.HINGLISH -> "जी सर, $timeStr का alarm सेट कर रहा हूँ।"
            LanguageStyle.ENGLISH -> "Setting an alarm for $timeStr, sir."
        }
        return ActionResult(true, "Alarm configured for $timeStr", msg, detectedLanguage = lang, verifiedCompletion = true)
    }

    private fun setTimer(durationSeconds: Int, label: String?, lang: LanguageStyle): ActionResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, durationSeconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label ?: "JARVIS Timer")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchErr = startExternalActivitySafe(intent, lang)
        if (launchErr != null) {
            return ActionResult(false, launchErr, launchErr, detectedLanguage = lang, verifiedCompletion = false)
        }
        val mins = durationSeconds / 60
        val secs = durationSeconds % 60
        val human = if (mins > 0) "$mins min" + (if (secs > 0) " $secs sec" else "") else "$secs sec"
        val msg = when (lang) {
            LanguageStyle.HINDI -> "जी सर, $human का टाइमर सेट कर रहा हूँ।"
            LanguageStyle.HINGLISH -> "जी सर, $human का timer लगा रहा हूँ।"
            LanguageStyle.ENGLISH -> "Starting a timer for $human, sir."
        }
        return ActionResult(true, "Timer configured ($human)", msg, detectedLanguage = lang, verifiedCompletion = true)
    }

    private fun setReminder(title: String, triggerTimeMillis: Long?, lang: LanguageStyle): ActionResult {
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            if (triggerTimeMillis != null) {
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, triggerTimeMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, triggerTimeMillis + 1_800_000L)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchErr = startExternalActivitySafe(intent, lang)
        if (launchErr != null) {
            return ActionResult(false, launchErr, launchErr, detectedLanguage = lang, verifiedCompletion = false)
        }
        val msg = when (lang) {
            LanguageStyle.HINDI -> "जी सर, \"$title\" का रिमाइंडर सेव करने के लिए कैलेंडर खोल दिया है।"
            LanguageStyle.HINGLISH -> "जी सर, \"$title\" का reminder save करने के लिए Calendar खोल दिया है।"
            LanguageStyle.ENGLISH -> "Opened Calendar reminder for \"$title\", sir. Tap Save to confirm."
        }
        return ActionResult(true, "Prepared reminder: \"$title\"", msg, detectedLanguage = lang, verifiedCompletion = true)
    }

    private fun adjustBrightness(
        action: BrightnessAction,
        levelPercent: Int?,
        lang: LanguageStyle
    ): ActionResult {
        if (!Settings.System.canWrite(appContext)) {
            val msg = when (lang) {
                LanguageStyle.HINDI -> "स्क्रीन की चमक बदलने के लिए कृपया 'Modify system settings' अनुमति चालू करें।"
                LanguageStyle.HINGLISH -> "Brightness बदलने के लिए Modify System Settings permission ज़रूरी है। Settings स्क्रीन खोल रहा हूँ।"
                LanguageStyle.ENGLISH -> "Write Settings permission is needed to change screen brightness."
            }
            try {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:${appContext.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(permIntent)
            } catch (_: Exception) {
            }
            return ActionResult(false, msg, msg, detectedLanguage = lang, verifiedCompletion = false)
        }

        return try {
            val resolver = appContext.contentResolver
            if (action == BrightnessAction.AUTO) {
                Settings.System.putInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                )
                val msg = when (lang) {
                    LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "जी सर, ऑटो ब्राइटनेस चालू कर दी है।"
                    LanguageStyle.ENGLISH -> "Auto brightness enabled, sir."
                }
                return ActionResult(true, "Enabled automatic brightness", msg, detectedLanguage = lang, verifiedCompletion = true)
            }

            Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            val currentRaw = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            val newRaw = when (action) {
                BrightnessAction.UP -> (currentRaw + 48).coerceIn(15, 255)
                BrightnessAction.DOWN -> (currentRaw - 48).coerceIn(15, 255)
                BrightnessAction.SET -> (((levelPercent ?: 50).coerceIn(5, 100) / 100f) * 255f).toInt().coerceIn(15, 255)
                BrightnessAction.AUTO -> currentRaw
            }
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, newRaw)
            val pct = ((newRaw / 255f) * 100f).toInt().coerceIn(1, 100)
            val msg = when (lang) {
                LanguageStyle.HINDI -> "जी सर, स्क्रीन की चमक $pct प्रतिशत कर दी है।"
                LanguageStyle.HINGLISH -> "जी सर, brightness $pct% कर दी है।"
                LanguageStyle.ENGLISH -> "Screen brightness set to $pct%, sir."
            }
            ActionResult(true, "Brightness set to $pct%", msg, detectedLanguage = lang, verifiedCompletion = true)
        } catch (e: Exception) {
            ActionResult(false, "Failed to adjust brightness: ${e.message}", detectedLanguage = lang, verifiedCompletion = false)
        }
    }

    private fun controlMedia(action: MediaAction, lang: LanguageStyle): ActionResult {
        val keyCode = when (action) {
            MediaAction.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            MediaAction.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            MediaAction.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            MediaAction.STOP -> KeyEvent.KEYCODE_MEDIA_STOP
        }
        return try {
            val now = SystemClock.uptimeMillis()
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
            val spoken = when (action) {
                MediaAction.PLAY -> when (lang) {
                    LanguageStyle.HINDI -> "जी सर, म्यूजिक चला रहा हूँ।"
                    LanguageStyle.HINGLISH -> "जी सर, music play कर दिया है।"
                    LanguageStyle.ENGLISH -> "Playing music, sir."
                }
                MediaAction.PAUSE, MediaAction.STOP -> when (lang) {
                    LanguageStyle.HINDI -> "जी सर, म्यूजिक रोक दिया है।"
                    LanguageStyle.HINGLISH -> "जी सर, music pause कर दिया है।"
                    LanguageStyle.ENGLISH -> "Paused music, sir."
                }
                MediaAction.NEXT -> when (lang) {
                    LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "जी सर, अगला गाना चला रहा हूँ।"
                    LanguageStyle.ENGLISH -> "Skipping to next track, sir."
                }
                MediaAction.PREVIOUS -> when (lang) {
                    LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "जी सर, पिछला गाना चला रहा हूँ।"
                    LanguageStyle.ENGLISH -> "Playing previous track, sir."
                }
                MediaAction.PLAY_PAUSE -> when (lang) {
                    LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "जी सर, म्यूजिक प्ले-पॉज़ टॉगल कर दिया है।"
                    LanguageStyle.ENGLISH -> "Toggled media playback, sir."
                }
            }
            ActionResult(true, "Media command sent: ${action.name}", spoken, detectedLanguage = lang, verifiedCompletion = true)
        } catch (e: Exception) {
            ActionResult(false, "Unable to control media: ${e.message}", detectedLanguage = lang, verifiedCompletion = false)
        }
    }

    private fun navigateMaps(destination: String, lang: LanguageStyle): ActionResult {
        val cleanDest = destination.trim()
        if (cleanDest.isEmpty()) {
            val err = when (lang) {
                LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "कृपया मंज़िल या जगह का नाम बताएं सर।"
                LanguageStyle.ENGLISH -> "Please specify a destination to navigate to, sir."
            }
            return ActionResult(false, err, err, detectedLanguage = lang, verifiedCompletion = false)
        }
        val navIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("google.navigation:q=${Uri.encode(cleanDest)}")
        ).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val geoFallback = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("geo:0,0?q=${Uri.encode(cleanDest)}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        val launchErr = startExternalActivitySafe(navIntent, lang)
            ?: return run {
                val msg = when (lang) {
                    LanguageStyle.HINDI -> "जी सर, \"$cleanDest\" का नेविगेशन गूगल मैप्स पर शुरू कर रहा हूँ।"
                    LanguageStyle.HINGLISH -> "जी सर, Google Maps पर \"$cleanDest\" का navigation चालू कर रहा हूँ।"
                    LanguageStyle.ENGLISH -> "Starting Maps navigation to $cleanDest, sir."
                }
                ActionResult(true, "Opened navigation to $cleanDest", msg, detectedLanguage = lang, verifiedCompletion = true)
            }

        val fallbackErr = startExternalActivitySafe(geoFallback, lang)
        return if (fallbackErr == null) {
            val msg = when (lang) {
                LanguageStyle.HINDI -> "जी सर, \"$cleanDest\" का नेविगेशन मैप्स पर शुरू कर रहा हूँ।"
                LanguageStyle.HINGLISH -> "जी सर, Maps पर \"$cleanDest\" का navigation चालू कर रहा हूँ।"
                LanguageStyle.ENGLISH -> "Starting Maps navigation to $cleanDest, sir."
            }
            ActionResult(true, "Opened navigation to $cleanDest", msg, detectedLanguage = lang, verifiedCompletion = true)
        } else {
            ActionResult(false, launchErr, fallbackErr, detectedLanguage = lang, verifiedCompletion = false)
        }
    }
}
