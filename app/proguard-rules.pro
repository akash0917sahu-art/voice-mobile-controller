# Keep JARVIS Accessibility, Foreground, Notification services and data models intact under R8
-keep class com.voicemobile.controller.service.** { *; }
-keep class com.voicemobile.controller.domain.** { *; }
-keep class com.voicemobile.controller.data.UserSettings { *; }
-keep class com.voicemobile.controller.data.PrivilegedBridgeMode { *; }
-keep class com.voicemobile.controller.data.AiProvider { *; }
-keep class com.voicemobile.controller.data.AppThemeMode { *; }
-keep class com.voicemobile.controller.voice.** { *; }
-dontwarn android.speech.**
