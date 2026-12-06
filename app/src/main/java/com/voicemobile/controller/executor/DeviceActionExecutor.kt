package com.voicemobile.controller.executor

import android.Manifest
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
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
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
import com.voicemobile.controller.service.AccessibilityBridge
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

    override suspend fun findContact(query: String): ContactEntry? = contactResolver.findContact(query)

    override suspend fun findMatchingContacts(query: String): List<ContactEntry> =
        contactResolver.findContacts(query)

    fun isInternetAvailable(): Boolean = weatherService.isInternetAvailable()

    override fun isWhatsAppInstalled(): Boolean {
        return isPackageInstalled("com.whatsapp") || isPackageInstalled("com.whatsapp.w4b")
    }

    override fun openWhatsAppChat(phoneNumber: String, draftText: String?): ActionResult {
        val defaultCountry = contactResolver.detectDefaultCountryDialCode()
        val waDigits = ContactResolver.toWhatsAppDigits(phoneNumber, defaultCountry)
        if (waDigits.isEmpty()) {
            return ActionResult(
                success = false,
                message = "Invalid phone number for WhatsApp.",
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

        return try {
            appContext.startActivity(intent)
            ActionResult(
                success = true,
                message = "Opened WhatsApp chat for $waDigits",
                verifiedCompletion = true
            )
        } catch (e: Exception) {
            ActionResult(
                success = false,
                message = "Failed to open WhatsApp chat: ${e.message}",
                verifiedCompletion = false
            )
        }
    }

    override suspend fun prepareWhatsAppDraft(draftText: String): Boolean {
        val service = AccessibilityBridge.getService() ?: return false
        repeat(16) {
            if (service.isWhatsAppInForeground()) {
                if (service.prepareWhatsAppDraft(draftText)) {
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
            return ActionResult(false, "Invalid phone number.", detectedLanguage = lang)
        }

        val hasCallPermission = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val action = if (hasCallPermission) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:${Uri.encode(digits)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            appContext.startActivity(intent)
            if (hasCallPermission) {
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
                    verifiedCompletion = true
                )
            }
        } catch (e: Exception) {
            ActionResult(
                success = false,
                message = "Failed to initiate call: ${e.message}",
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
        return try {
            appContext.startActivity(intent)
            ActionResult(
                success = true,
                message = "Opened Contacts",
                spokenFeedback = JarvisResponses.openingApp("Contacts", lang),
                detectedLanguage = lang,
                verifiedCompletion = true
            )
        } catch (e: Exception) {
            ActionResult(false, "Unable to open Contacts: ${e.message}", detectedLanguage = lang)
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

        if (appLower.contains("chrome") || appLower.contains("google") || appLower.contains("browser")) {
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
                    appContext.startActivity(launch)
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
        return try {
            appContext.startActivity(intent)
            val msg = when (lang) {
                LanguageStyle.HINDI -> "जी सर, $targetName में \"$query\" खोज रहा हूँ।"
                LanguageStyle.HINGLISH -> "जी सर, $targetName पर \"$query\" search कर रहा हूँ।"
                LanguageStyle.ENGLISH -> "Searching $targetName for \"$query\", sir."
            }
            ActionResult(true, "Opened $targetName search for \"$query\"", msg, lang, verifiedCompletion = true)
        } catch (e: Exception) {
            ActionResult(false, "Unable to open $targetName search: ${e.message}", detectedLanguage = lang, verifiedCompletion = false)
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
            is VoiceCommand.Volume -> adjustVolume(command.action, lang)
            is VoiceCommand.Torch -> setTorch(command.enabled, lang)
            is VoiceCommand.OpenSettings -> openSettings(command.section, lang)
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

    private fun launchApp(appQuery: String, lang: LanguageStyle): ActionResult {
        val installedApps = queryLaunchableApps()
        val match = AppNameMatcher.findBestMatch(appQuery, installedApps)
            ?: return ActionResult(
                success = false,
                message = "Could not find an installed app matching \"$appQuery\".",
                spokenFeedback = JarvisResponses.appNotFound(appQuery, lang),
                detectedLanguage = lang,
                verifiedCompletion = false
            )

        val launchIntent = packageManager.getLaunchIntentForPackage(match.packageName)
            ?: return ActionResult(
                success = false,
                message = "App \"${match.label}\" cannot be launched.",
                spokenFeedback = JarvisResponses.appNotFound(match.label, lang),
                detectedLanguage = lang,
                verifiedCompletion = false
            )

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            appContext.startActivity(launchIntent)
            ActionResult(
                success = true,
                message = "Opened ${match.label} (${match.packageName})",
                spokenFeedback = JarvisResponses.openingApp(match.label, lang),
                detectedLanguage = lang,
                verifiedCompletion = true
            )
        } catch (e: Exception) {
            ActionResult(
                success = false,
                message = "Failed to open ${match.label}: ${e.message}",
                spokenFeedback = "Failed to open ${match.label}",
                detectedLanguage = lang,
                verifiedCompletion = false
            )
        }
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

    private fun adjustVolume(action: VolumeAction, lang: LanguageStyle): ActionResult {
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
                    ActionResult(true, "Volume set to maximum", spoken, detectedLanguage = lang)
                }
            }
        } catch (_: SecurityException) {
            ActionResult(
                false,
                "Cannot modify volume due to Do Not Disturb policy.",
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
                    detectedLanguage = lang
                )
            } else {
                ActionResult(
                    true,
                    "Flashlight turned OFF",
                    when (lang) {
                        LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "जी सर, टॉर्च बंद कर दी है।"
                        LanguageStyle.ENGLISH -> "Flashlight turned off, sir."
                    },
                    detectedLanguage = lang
                )
            }
        } catch (e: Exception) {
            ActionResult(
                success = false,
                message = "Failed to toggle flashlight: ${e.message}",
                spokenFeedback = "Could not toggle flashlight",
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
            SettingsSection.GENERAL -> Settings.ACTION_SETTINGS
        }

        val intent = Intent(action).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            appContext.startActivity(intent)
            val label = section.name.lowercase().replace('_', ' ')
            val spoken = when (lang) {
                LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "जी सर, $label सेटिंग्स खोल रहा हूँ।"
                LanguageStyle.ENGLISH -> "Opening $label settings, sir."
            }
            ActionResult(true, "Opened $label settings", spoken, detectedLanguage = lang)
        } catch (e: Exception) {
            ActionResult(false, "Unable to open settings: ${e.message}", detectedLanguage = lang)
        }
    }
}
