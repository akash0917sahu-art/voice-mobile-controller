package com.voicemobile.controller.domain.model

enum class SafeAliasTarget(val displayLabel: String, val requiresArgument: Boolean) {
    OPEN_APP("Open App", true),
    NAVIGATE_BACK("Go Back", false),
    NAVIGATE_HOME("Go Home", false),
    SCROLL_DOWN("Scroll Down", false),
    SCROLL_UP("Scroll Up", false),
    TORCH_ON("Flashlight On", false),
    TORCH_OFF("Flashlight Off", false),
    VOLUME_UP("Volume Up", false),
    VOLUME_DOWN("Volume Down", false),
    VOLUME_MUTE("Mute Volume", false),
    OPEN_WIFI_SETTINGS("Open Wi-Fi Settings", false),
    GET_BATTERY("Check Battery", false),
    GET_WEATHER("Check Weather", false),
    GET_TIME("Check Time", false),
    OPEN_CONTACTS("Open Contacts", false);

    fun toVoiceCommand(argument: String?): VoiceCommand? = when (this) {
        OPEN_APP -> argument?.takeIf { it.isNotBlank() }?.let { VoiceCommand.OpenApp(it) }
        NAVIGATE_BACK -> VoiceCommand.Navigate(NavigationTarget.BACK)
        NAVIGATE_HOME -> VoiceCommand.Navigate(NavigationTarget.HOME)
        SCROLL_DOWN -> VoiceCommand.Scroll(ScrollDirection.DOWN)
        SCROLL_UP -> VoiceCommand.Scroll(ScrollDirection.UP)
        TORCH_ON -> VoiceCommand.Torch(true)
        TORCH_OFF -> VoiceCommand.Torch(false)
        VOLUME_UP -> VoiceCommand.Volume(VolumeAction.UP)
        VOLUME_DOWN -> VoiceCommand.Volume(VolumeAction.DOWN)
        VOLUME_MUTE -> VoiceCommand.Volume(VolumeAction.MUTE)
        OPEN_WIFI_SETTINGS -> VoiceCommand.OpenSettings(SettingsSection.WIFI)
        GET_BATTERY -> VoiceCommand.GetBatteryStatus
        GET_WEATHER -> VoiceCommand.GetWeather(argument?.takeIf { it.isNotBlank() })
        GET_TIME -> VoiceCommand.GetTime
        OPEN_CONTACTS -> VoiceCommand.OpenContacts
    }
}

data class CommandAlias(
    val id: String,
    val phrase: String,
    val target: SafeAliasTarget,
    val argument: String? = null
)
