package com.voicemobile.controller.executor

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.SettingsSection
import com.voicemobile.controller.domain.model.VoiceCommand
import com.voicemobile.controller.domain.model.VolumeAction
import com.voicemobile.controller.domain.parser.AppNameMatcher
import com.voicemobile.controller.domain.parser.LaunchableAppInfo
import com.voicemobile.controller.service.AccessibilityBridge

class DeviceActionExecutor(
    context: Context,
    private val privilegedBridge: PrivilegedCommandBridge = PrivilegedCommandBridge()
) {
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
    }

    fun release() {
        try {
            cameraManager.unregisterTorchCallback(torchCallback)
        } catch (_: Exception) {
        }
    }

    suspend fun execute(
        command: VoiceCommand,
        privilegedMode: PrivilegedBridgeMode = PrivilegedBridgeMode.DISABLED
    ): ActionResult {
        return when (command) {
            is VoiceCommand.OpenApp -> launchApp(command.appQuery)
            is VoiceCommand.Navigate -> executeNavigation(command, privilegedMode)
            is VoiceCommand.Scroll -> requireAccessibility { it.scroll(command.direction) }
            is VoiceCommand.TapTarget -> requireAccessibility { it.tapElementByText(command.targetText) }
            is VoiceCommand.TypeText -> requireAccessibility { it.typeText(command.text) }
            is VoiceCommand.Volume -> adjustVolume(command.action)
            is VoiceCommand.Torch -> setTorch(command.enabled)
            is VoiceCommand.OpenSettings -> openSettings(command.section)
            VoiceCommand.StopListening -> ActionResult(true, "Listening stopped", "Stopped listening")
            VoiceCommand.Help -> ActionResult(
                true,
                "Opened voice command tips. Try: Open YouTube, Scroll down, Volume badhao, Torch on, Wi-Fi settings kholo.",
                "You can say open YouTube, scroll down, volume up, torch on, or back"
            )
            is VoiceCommand.Unknown -> ActionResult(
                success = false,
                message = if (command.rawText.isBlank()) {
                    "No speech detected."
                } else {
                    "Unrecognized command: \"${command.rawText}\""
                },
                spokenFeedback = "Sorry, I did not understand that command"
            )
        }
    }

    private suspend fun executeNavigation(
        command: VoiceCommand.Navigate,
        privilegedMode: PrivilegedBridgeMode
    ): ActionResult {
        val service = AccessibilityBridge.getService()
        if (service != null) {
            return service.performNavigation(command.target)
        }
        val fallback = privilegedBridge.tryNavigationFallback(privilegedMode, command.target)
        if (fallback != null) {
            return fallback
        }
        return ActionResult(
            success = false,
            message = "Accessibility Service is not enabled. Enable it to use navigation commands.",
            spokenFeedback = "Please enable the Accessibility Service first"
        )
    }

    private inline fun requireAccessibility(
        block: (com.voicemobile.controller.service.VoiceAccessibilityService) -> ActionResult
    ): ActionResult {
        val service = AccessibilityBridge.getService()
            ?: return ActionResult(
                success = false,
                message = "Accessibility Service is not enabled. Enable it from the Permission card.",
                spokenFeedback = "Please enable the Accessibility Service first"
            )
        return block(service)
    }

    private fun launchApp(appQuery: String): ActionResult {
        val installedApps = queryLaunchableApps()
        val match = AppNameMatcher.findBestMatch(appQuery, installedApps)
            ?: return ActionResult(
                success = false,
                message = "Could not find an installed app matching \"$appQuery\".",
                spokenFeedback = "Could not find $appQuery"
            )

        val launchIntent = packageManager.getLaunchIntentForPackage(match.packageName)
            ?: return ActionResult(
                success = false,
                message = "App \"${match.label}\" cannot be launched.",
                spokenFeedback = "Cannot open ${match.label}"
            )

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            appContext.startActivity(launchIntent)
            ActionResult(
                success = true,
                message = "Opened ${match.label} (${match.packageName})",
                spokenFeedback = "Opening ${match.label}"
            )
        } catch (e: Exception) {
            ActionResult(
                success = false,
                message = "Failed to open ${match.label}: ${e.message}",
                spokenFeedback = "Failed to open ${match.label}"
            )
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

    private fun adjustVolume(action: VolumeAction): ActionResult {
        return try {
            when (action) {
                VolumeAction.UP -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_RAISE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    ActionResult(true, "Volume increased", "Volume up")
                }
                VolumeAction.DOWN -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI
                    )
                    ActionResult(true, "Volume decreased", "Volume down")
                }
                VolumeAction.MUTE -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_MUTE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    ActionResult(true, "Media volume muted", "Muted")
                }
                VolumeAction.UNMUTE -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_UNMUTE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    ActionResult(true, "Media volume unmuted", "Unmuted")
                }
                VolumeAction.MAX -> {
                    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    audioManager.setStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        max,
                        AudioManager.FLAG_SHOW_UI
                    )
                    ActionResult(true, "Volume set to maximum", "Volume at maximum")
                }
            }
        } catch (e: SecurityException) {
            ActionResult(false, "Cannot modify volume due to Do Not Disturb policy.")
        }
    }

    private fun setTorch(enabled: Boolean?): ActionResult {
        val cameraId = findTorchCameraId()
            ?: return ActionResult(
                success = false,
                message = "No camera flash unit found on this device.",
                spokenFeedback = "Flashlight not available"
            )

        val targetState = enabled ?: !isTorchOn
        return try {
            cameraManager.setTorchMode(cameraId, targetState)
            isTorchOn = targetState
            if (targetState) {
                ActionResult(true, "Flashlight turned ON", "Torch on")
            } else {
                ActionResult(true, "Flashlight turned OFF", "Torch off")
            }
        } catch (e: Exception) {
            ActionResult(
                success = false,
                message = "Failed to toggle flashlight: ${e.message}",
                spokenFeedback = "Could not toggle flashlight"
            )
        }
    }

    private fun findTorchCameraId(): String? {
        return try {
            val ids = cameraManager.cameraIdList
            // Prefer rear-facing camera with flash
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

    private fun openSettings(section: SettingsSection): ActionResult {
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
            ActionResult(true, "Opened $label settings", "Opening $label settings")
        } catch (e: Exception) {
            ActionResult(false, "Unable to open settings: ${e.message}")
        }
    }
}
