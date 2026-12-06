package com.voicemobile.controller.domain.model

sealed interface VoiceCommand {
    data class OpenApp(val appQuery: String) : VoiceCommand

    data class CloseApp(val appQuery: String? = null) : VoiceCommand

    data class SearchInApp(
        val appQuery: String? = null,
        val query: String
    ) : VoiceCommand

    data class Navigate(val target: NavigationTarget) : VoiceCommand

    data class Scroll(val direction: ScrollDirection) : VoiceCommand

    data class TapTarget(val targetText: String) : VoiceCommand

    data class TypeText(val text: String) : VoiceCommand

    data class Volume(val action: VolumeAction) : VoiceCommand

    data class Torch(val enabled: Boolean?) : VoiceCommand

    data class OpenSettings(val section: SettingsSection) : VoiceCommand

    data class CallContact(val contactQuery: String) : VoiceCommand

    data class SendWhatsAppMessage(
        val contactQuery: String,
        val messageText: String? = null
    ) : VoiceCommand

    data object OpenContacts : VoiceCommand

    data object GetBatteryStatus : VoiceCommand

    data class GetWeather(val cityQuery: String? = null) : VoiceCommand

    data object GetTime : VoiceCommand

    data class SelectOption(val index: Int, val rawText: String) : VoiceCommand

    data object ConfirmAction : VoiceCommand

    data object CancelAction : VoiceCommand

    data object StopListening : VoiceCommand

    data object Help : VoiceCommand

    data class LearnAlias(
        val phrase: String,
        val target: SafeAliasTarget,
        val argument: String? = null
    ) : VoiceCommand

    data class Unknown(val rawText: String) : VoiceCommand
}

enum class NavigationTarget {
    BACK,
    HOME,
    RECENTS,
    NOTIFICATIONS,
    QUICK_SETTINGS,
    LOCK_SCREEN,
    SCREENSHOT
}

enum class ScrollDirection {
    UP,
    DOWN,
    LEFT,
    RIGHT
}

enum class VolumeAction {
    UP,
    DOWN,
    MUTE,
    UNMUTE,
    MAX
}

enum class SettingsSection {
    WIFI,
    BLUETOOTH,
    ACCESSIBILITY,
    DISPLAY,
    SOUND,
    APPS,
    GENERAL
}
