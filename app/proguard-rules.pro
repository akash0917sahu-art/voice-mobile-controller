# Keep VoiceAccessibilityService and data models intact under R8
-keep class com.voicemobile.controller.service.VoiceAccessibilityService { *; }
-keep class com.voicemobile.controller.service.VoiceForegroundService { *; }
-keep class com.voicemobile.controller.domain.model.** { *; }
