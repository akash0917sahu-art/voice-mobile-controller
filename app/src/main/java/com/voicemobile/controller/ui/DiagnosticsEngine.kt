package com.voicemobile.controller.ui

import com.voicemobile.controller.data.UserSettings
import com.voicemobile.controller.executor.AiDiagnostics

enum class DiagnosticSeverity {
    OK,
    WARNING,
    CRITICAL
}

enum class DiagnosticActionType {
    NONE,
    REQUEST_MIC,
    REQUEST_CONTACTS_CALL,
    OPEN_ACCESSIBILITY,
    OPEN_NOTIFICATION_ACCESS,
    OPEN_WRITE_SETTINGS,
    OPEN_BATTERY_SETTINGS,
    TEST_AI_CONNECTION
}

data class DiagnosticItem(
    val id: String,
    val title: String,
    val severity: DiagnosticSeverity,
    val statusText: String,
    val reason: String,
    val requiredSetting: String,
    val suggestedSolution: String,
    val fixLabel: String? = null,
    val actionType: DiagnosticActionType = DiagnosticActionType.NONE
)

data class SystemDiagnosticsSnapshot(
    val items: List<DiagnosticItem> = emptyList(),
    val issueCount: Int = 0,
    val onlineModeAvailable: Boolean = false
)

/**
 * Live 10-field developer command pipeline debugger snapshot.
 * Never exposes API keys or private message tokens unnecessarily.
 */
data class CommandDebugSnapshot(
    val executionId: String = "—",
    val recognizedText: String = "",
    val detectedLanguage: String = "HINGLISH",
    val detectedIntent: String = "Idle",
    val selectedApp: String = "—",
    val selectedContact: String = "—",
    val actionExecuted: String = "—",
    val executionResult: String = "Waiting for command...",
    val errorDetails: String = "None",
    val aiStatus: String = "Local NLU Ready",
    val ttsStatus: String = "Initializing TTS..."
)

object DiagnosticsBuilder {

    fun build(
        permissions: PermissionStatus,
        connectedApps: ConnectedAppsStatus,
        settings: UserSettings,
        aiDiagnostics: AiDiagnostics,
        isForegroundServiceRunning: Boolean,
        failedCommandCount: Int
    ): SystemDiagnosticsSnapshot {
        val list = mutableListOf<DiagnosticItem>()

        // 1. Microphone
        list.add(
            DiagnosticItem(
                id = "mic",
                title = "Microphone Access",
                severity = if (permissions.hasMicPermission) DiagnosticSeverity.OK else DiagnosticSeverity.CRITICAL,
                statusText = if (permissions.hasMicPermission) "Fixed / Granted" else "Permission Missing",
                reason = if (permissions.hasMicPermission) "Microphone audio capture is permitted." else "Voice recognition cannot listen without RECORD_AUDIO permission.",
                requiredSetting = "android.permission.RECORD_AUDIO",
                suggestedSolution = if (permissions.hasMicPermission) "Ready for voice input." else "Tap Grant Mic to allow audio capture.",
                fixLabel = if (permissions.hasMicPermission) null else "Grant Mic",
                actionType = DiagnosticActionType.REQUEST_MIC
            )
        )

        // 2. Speech Recognition Availability
        list.add(
            DiagnosticItem(
                id = "speech",
                title = "Android SpeechRecognizer",
                severity = if (permissions.isSpeechAvailable) DiagnosticSeverity.OK else DiagnosticSeverity.CRITICAL,
                statusText = if (permissions.isSpeechAvailable) "Service Available" else "Unavailable",
                reason = if (permissions.isSpeechAvailable) "System speech recognition service is installed." else "Google App / Speech Services by Google is disabled or missing.",
                requiredSetting = "System Speech Recognition Engine",
                suggestedSolution = if (permissions.isSpeechAvailable) "Online & supported offline packs active." else "Enable or install Google Speech Services in Android Settings."
            )
        )

        // 3. Accessibility Service
        val accSeverity = when {
            permissions.isAccessibilityConnected -> DiagnosticSeverity.OK
            permissions.isAccessibilityEnabledInSettings -> DiagnosticSeverity.WARNING
            else -> DiagnosticSeverity.WARNING
        }
        list.add(
            DiagnosticItem(
                id = "accessibility",
                title = "Accessibility Automation & Screen Control",
                severity = accSeverity,
                statusText = when {
                    permissions.isAccessibilityConnected -> "Connected"
                    permissions.isAccessibilityEnabledInSettings -> "Awaiting System Bind"
                    else -> "Disabled"
                },
                reason = if (permissions.isAccessibilityConnected) {
                    "UI navigation, Tap, Scroll, Screen Reading & WhatsApp verification are active."
                } else {
                    "Android blocks cross-app taps, screen reading, and WhatsApp send verification while disabled."
                },
                requiredSetting = "Accessibility → JARVIS Voice Controller",
                suggestedSolution = if (permissions.isAccessibilityConnected) "Working normally." else "Open Accessibility Settings and turn ON JARVIS Voice Controller.",
                fixLabel = if (permissions.isAccessibilityConnected) null else "Enable Accessibility",
                actionType = DiagnosticActionType.OPEN_ACCESSIBILITY
            )
        )

        // 4. Contacts & Calling
        val commOk = permissions.hasContactsPermission && permissions.hasCallPhonePermission
        list.add(
            DiagnosticItem(
                id = "comm",
                title = "Contacts, Calls & SMS Lookup",
                severity = if (commOk) DiagnosticSeverity.OK else DiagnosticSeverity.WARNING,
                statusText = if (commOk) "Granted" else "Restricted",
                reason = if (commOk) "Contact search and direct calling are permitted." else "Cannot resolve Suraj/Papa contacts or place direct calls without Contacts/Phone permissions.",
                requiredSetting = "READ_CONTACTS + CALL_PHONE",
                suggestedSolution = if (commOk) "Ready." else "Tap Grant to allow Contacts and Calling.",
                fixLabel = if (commOk) null else "Grant Contacts & Call",
                actionType = DiagnosticActionType.REQUEST_CONTACTS_CALL
            )
        )

        // 5. Notification Listener
        list.add(
            DiagnosticItem(
                id = "notif_listener",
                title = "Notification Reader Service",
                severity = if (permissions.isNotificationAccessEnabled) DiagnosticSeverity.OK else DiagnosticSeverity.WARNING,
                statusText = if (permissions.isNotificationAccessEnabled) "Active (OTP Masked)" else "Off",
                reason = if (permissions.isNotificationAccessEnabled) {
                    "JARVIS can summarize WhatsApp/app alerts safely."
                } else {
                    "Android isolates notifications unless Notification Access is explicitly enabled."
                },
                requiredSetting = "Notification Access → JARVIS Notification Reader",
                suggestedSolution = if (permissions.isNotificationAccessEnabled) "Active." else "Enable Notification Reader if you want voice notification summaries.",
                fixLabel = if (permissions.isNotificationAccessEnabled) null else "Notification Access",
                actionType = DiagnosticActionType.OPEN_NOTIFICATION_ACCESS
            )
        )

        // 6. Brightness Write Settings
        list.add(
            DiagnosticItem(
                id = "brightness",
                title = "System Brightness Write Access",
                severity = if (permissions.hasWriteSettingsPermission) DiagnosticSeverity.OK else DiagnosticSeverity.WARNING,
                statusText = if (permissions.hasWriteSettingsPermission) "Granted" else "Needs Modify Settings",
                reason = if (permissions.hasWriteSettingsPermission) {
                    "Voice brightness % adjustments work directly."
                } else {
                    "Android requires WRITE_SETTINGS permission to adjust global screen brightness."
                },
                requiredSetting = "Modify system settings",
                suggestedSolution = if (permissions.hasWriteSettingsPermission) "Ready." else "Allow Modify system settings.",
                fixLabel = if (permissions.hasWriteSettingsPermission) null else "Allow Brightness",
                actionType = DiagnosticActionType.OPEN_WRITE_SETTINGS
            )
        )

        // 7. Internet & Online/Offline Mode
        list.add(
            DiagnosticItem(
                id = "internet",
                title = "Internet Connectivity & Mode",
                severity = if (connectedApps.internetConnected) DiagnosticSeverity.OK else DiagnosticSeverity.WARNING,
                statusText = if (connectedApps.internetConnected) "Online Mode Active" else "Offline Mode Active",
                reason = if (connectedApps.internetConnected) {
                    "Weather lookup, web search, and optional cloud AI are available."
                } else {
                    "No validated internet. Offline Mode handles apps, clock, alarms, torch, volume & contacts."
                },
                requiredSetting = "Wi-Fi or Mobile Data",
                suggestedSolution = if (connectedApps.internetConnected) "All online & offline modes operational." else "Connect to Wi-Fi/Mobile Data for Weather & Cloud AI."
            )
        )

        // 8. AI Brain Provider & Telemetry
        val aiOk = !settings.aiBrainEnabled || (settings.aiApiKey.isNotBlank() && aiDiagnostics.lastErrorMessage == null)
        val aiStatus = when {
            !settings.aiBrainEnabled -> "Offline NLU Only (No LLM configured)"
            settings.aiApiKey.isBlank() -> "Enabled but API Key Missing"
            aiDiagnostics.lastErrorMessage != null -> "Error (${aiDiagnostics.lastErrorMessage})"
            aiDiagnostics.successfulRequests > 0 -> "Connected (${aiDiagnostics.lastLatencyMillis}ms)"
            else -> "Configured (${settings.aiProvider.displayName})"
        }
        list.add(
            DiagnosticItem(
                id = "ai_provider",
                title = "AI Brain Provider & API Health",
                severity = if (aiOk) DiagnosticSeverity.OK else DiagnosticSeverity.WARNING,
                statusText = aiStatus,
                reason = "Requests: ${aiDiagnostics.totalRequests}, Success: ${aiDiagnostics.successfulRequests}, Rate-limits: ${aiDiagnostics.rateLimitHits}, Timeouts: ${aiDiagnostics.timeoutHits}",
                requiredSetting = "Settings → AI Language Model Brain",
                suggestedSolution = if (!settings.aiBrainEnabled) {
                    "Optional: enable Gemini or OpenAI key in Settings for cloud Q&A."
                } else {
                    "Tap Test Connection to verify live API response."
                },
                fixLabel = if (settings.aiBrainEnabled) "Test AI API" else null,
                actionType = DiagnosticActionType.TEST_AI_CONNECTION
            )
        )

        // 9. Background Listening & Battery Optimization
        val battSeverity = when {
            permissions.isBatteryOptimizationIgnored -> DiagnosticSeverity.OK
            settings.continuousListenEnabled || settings.wakeWordEnabled -> DiagnosticSeverity.WARNING
            else -> DiagnosticSeverity.OK
        }
        list.add(
            DiagnosticItem(
                id = "battery",
                title = "Background Service & Battery Saver",
                severity = battSeverity,
                statusText = buildString {
                    append(if (isForegroundServiceRunning) "Foreground Mic Running" else "Standby")
                    append(" • ")
                    append(if (permissions.isBatteryOptimizationIgnored) "Unrestricted" else "Battery Optimized")
                },
                reason = if (permissions.isBatteryOptimizationIgnored) {
                    "Battery optimization is disabled for JARVIS; continuous mode stays reliable."
                } else {
                    "OEM battery savers may pause background continuous mic or foreground service."
                },
                requiredSetting = "Battery → Unrestricted",
                suggestedSolution = if (permissions.isBatteryOptimizationIgnored) "Optimal." else "Set Battery Optimization to Unrestricted for continuous/wake-word listening.",
                fixLabel = if (permissions.isBatteryOptimizationIgnored) null else "Battery Settings",
                actionType = DiagnosticActionType.OPEN_BATTERY_SETTINGS
            )
        )

        // 10. Recent Execution Health
        list.add(
            DiagnosticItem(
                id = "exec_health",
                title = "Recent Command Execution Health",
                severity = if (failedCommandCount == 0) DiagnosticSeverity.OK else DiagnosticSeverity.WARNING,
                statusText = if (failedCommandCount == 0) "0 Failures" else "$failedCommandCount Recent Failure(s)",
                reason = if (failedCommandCount == 0) {
                    "All recent commands completed or paused cleanly for confirmation."
                } else {
                    "Check History tab to inspect missing permissions or unrecognized phrases."
                },
                requiredSetting = "History Tab Telemetry",
                suggestedSolution = if (failedCommandCount == 0) "Healthy." else "Grant any missing permission listed above and re-run failed commands from History."
            )
        )

        return SystemDiagnosticsSnapshot(
            items = list,
            issueCount = list.count { it.severity != DiagnosticSeverity.OK },
            onlineModeAvailable = connectedApps.internetConnected
        )
    }
}
