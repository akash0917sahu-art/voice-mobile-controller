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

    data class Volume(
        val action: VolumeAction,
        val levelPercent: Int? = null
    ) : VoiceCommand

    data class Torch(val enabled: Boolean?) : VoiceCommand

    data class Brightness(
        val action: BrightnessAction,
        val levelPercent: Int? = null
    ) : VoiceCommand

    data class MediaControl(val action: MediaAction) : VoiceCommand

    data class OpenSettings(val section: SettingsSection) : VoiceCommand

    data class CallContact(val contactQuery: String) : VoiceCommand

    data class SendWhatsAppMessage(
        val contactQuery: String,
        val messageText: String? = null
    ) : VoiceCommand

    data class OpenWhatsAppChat(val contactQuery: String) : VoiceCommand

    data class ComposeSms(
        val contactQuery: String,
        val messageText: String? = null
    ) : VoiceCommand

    data class ComposeEmail(
        val recipientQuery: String,
        val subject: String? = null,
        val body: String? = null
    ) : VoiceCommand

    data object OpenContacts : VoiceCommand

    data object GetBatteryStatus : VoiceCommand

    data object GetDeviceInfo : VoiceCommand

    data class GetWeather(val cityQuery: String? = null) : VoiceCommand

    data object GetTime : VoiceCommand

    data object GetDate : VoiceCommand

    data class SetAlarm(
        val hour24: Int,
        val minute: Int,
        val label: String? = null
    ) : VoiceCommand

    data class SetTimer(
        val durationSeconds: Int,
        val label: String? = null
    ) : VoiceCommand

    data class SetReminder(
        val title: String,
        val triggerTimeMillis: Long? = null
    ) : VoiceCommand

    data class ManageTask(
        val action: TaskCommandAction,
        val title: String? = null,
        val repeatRule: TaskRepeatRule = TaskRepeatRule.NONE
    ) : VoiceCommand

    data class NavigateMaps(val destination: String) : VoiceCommand

    data class ReadNotifications(val filterApp: String? = null) : VoiceCommand

    data object ReadScreen : VoiceCommand

    data object ClearMemory : VoiceCommand

    data object WakeOnly : VoiceCommand

    data object StopSpeaking : VoiceCommand

    data object RepeatLastResponse : VoiceCommand

    data class ChatReply(val message: String) : VoiceCommand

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
    MAX,
    SET
}

enum class BrightnessAction {
    UP,
    DOWN,
    SET,
    AUTO
}

enum class MediaAction {
    PLAY_PAUSE,
    PLAY,
    PAUSE,
    NEXT,
    PREVIOUS,
    STOP
}

enum class SettingsSection {
    WIFI,
    BLUETOOTH,
    ACCESSIBILITY,
    DISPLAY,
    SOUND,
    APPS,
    BATTERY_SAVER,
    MOBILE_DATA,
    GENERAL
}

enum class TaskCommandAction {
    ADD,
    LIST,
    COMPLETE
}

enum class TaskRepeatRule(val label: String) {
    NONE("One-time"),
    DAILY("Daily"),
    WEEKLY("Weekly")
}
