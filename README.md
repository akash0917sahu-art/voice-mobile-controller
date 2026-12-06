# JARVIS Voice Mobile Controller (Android / Kotlin)

A production-structured Android Studio (Kotlin + Jetpack Compose Material 3) multilingual conversational voice assistant supporting **Hindi (`hi-IN`)**, **English (`en-IN` / `en-US`)**, and **Hinglish** with automatic language detection, context-aware conversations, natural TTS, and honest verified execution.

## Key Capabilities

- **3-Language Support & Auto-Detection (`LanguageDetector`)**:
  - Automatically detects **Hindi**, **English**, or **Hinglish** from your utterance and responds in the same language (with optional override in Settings).
- **Natural Human-Like TTS (`TtsFeedbackManager`)**:
  - Selects high-quality `hi-IN` / `en-IN` / `en-US` voices per response language, avoids consecutive duplicate announcements, and supports **adjustable Voice Speed (`0.75x`–`1.5x`) and Voice Volume (`20%`–`100%`)** in Settings.
  - Automatically pauses speech recognition while speaking so JARVIS never triggers on its own voice.
- **Smart Action Announcements, Context Memory & Honest Status (`ConversationManager`)**:
  - Announces actions before executing (e.g., `"जी सर, सूरज भाई की WhatsApp चैट खोल रहा हूँ।"`).
  - Multi-turn WhatsApp messaging: remembers the active contact across turns (`"Suraj bhai ko message karo"` → `"Main ghar aa raha hoon"` → `"Haan bhej do"`), drafts into WhatsApp, asks confirmation, clicks Send via Accessibility, and **verifies the draft cleared** before confirming delivery.
  - Smart Calling (`ContactResolver` + `CallStateMonitor`): resolves contacts (including relations like `Papa`, `Mummy`, `brother`, and honorifics like `bhai`), asks confirmation before placing `ACTION_CALL`, monitors real `TelephonyManager` state (`IDLE` / `RINGING` / `OFFHOOK`), and never claims the recipient answered unless confirmed.
  - Live **Weather** (Open-Meteo HTTPS API with real `ConnectivityManager` check) and **Time** queries.
- **Accessibility Control Engine (`VoiceAccessibilityService`)**:
  - Global navigation (`Back`, `Home`, `Recents`, `Notifications`, `Quick Settings`, API 28+ `Lock Screen` & `Screenshot`), UI element tap by spoken text/description, `UP`/`DOWN`/`LEFT`/`RIGHT` scrolling, text input, and WhatsApp draft/send verification.
- **Device Actions (`DeviceActionExecutor`)**:
  - Launch installed apps (including Hindi Devanagari transliterations), media volume/mute via `AudioManager`, camera flashlight via `CameraManager`, System Settings shortcuts, and an optional **disabled-by-default** Root (`su`) / Shizuku (`rish`) bridge.

---

## Project Structure

```text
voice-mobile-controller/
├── .github/workflows/build-apk.yml   # GitHub Actions CI (unit tests + debug APK)
├── gradle/libs.versions.toml         # Version catalog (AGP 8.7.3, Kotlin 2.0.21, Compose BOM)
├── build.gradle.kts
├── settings.gradle.kts
└── app/
    ├── build.gradle.kts              # compileSdk 35, minSdk 26, targetSdk 35
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── res/xml/accessibility_service_config.xml
        │   └── java/com/voicemobile/controller/
        │       ├── MainActivity.kt
        │       ├── data/             # AppPreferences, ContactResolver
        │       ├── domain/model/     # VoiceCommand, ConversationState, JarvisResponses, ActionResult
        │       ├── domain/parser/    # LanguageDetector, VoiceCommandParser, ConversationManager, Matchers
        │       ├── executor/         # DeviceActionExecutor, WeatherService, CallStateMonitor, PrivilegedCommandBridge
        │       ├── service/          # VoiceAccessibilityService, AccessibilityBridge, VoiceForegroundService
        │       ├── ui/               # MainViewModel, ControlScreen, CommandsGuideScreen, SettingsScreen
        │       └── voice/            # VoiceListenerManager, TtsFeedbackManager, VoiceLanguage
        └── test/java/com/voicemobile/controller/
            ├── VoiceCommandParserTest.kt
            ├── LanguageDetectorTest.kt
            ├── ConversationManagerTest.kt
            ├── ContactMatcherTest.kt
            └── AppNameMatcherTest.kt
```

---

## Example Commands

| Intent | English | Hinglish | Hindi |
|---|---|---|---|
| WhatsApp message | `Send a message to Suraj saying I am coming home` | `Jarvis, Suraj bhai ko message bhejo` | `सूरज भाई को व्हाट्सएप मैसेज भेजो` |
| Smart call | `Call my brother` | `Papa ko phone lagao` / `Suraj bhai ko call karo` | `पापा को फोन लगाओ` |
| Weather | `What's the weather?` | `Mujhe weather batao` / `Delhi ka weather batao` | `मुझे मौसम बताओ` |
| Time | `What's the time?` | `Time kya hua hai?` | `समय क्या हुआ है?` |
| Open app | `Open WhatsApp` | `WhatsApp kholo` / `YouTube chalu karo` | `व्हाट्सएप खोलो` |
| Navigation & system | `go back`, `take screenshot`, `lock screen` | `back jao`, `screenshot lo` | `वापस जाओ`, `स्क्रीनशॉट लो` |
| Hardware & settings | `volume up`, `torch on`, `open wifi settings` | `volume badhao`, `torch jalao`, `Wi-Fi settings kholo` | `वॉल्यूम बढ़ाओ`, `वाईफाई सेटिंग्स` |

---

## Build & Install

### Option 1: GitHub Actions (Automatic Cloud Build)

1. Push to GitHub (or run **Actions → Build Android APK → Run workflow**).
2. CI runs `gradle testDebugUnitTest --no-daemon` and `gradle assembleDebug --no-daemon`.
3. Download `voice-mobile-controller-debug-apk` from the workflow artifacts and install `app-debug.apk` on your Android 8.0+ (API 26+) device.

### Option 2: Android Studio / Local CLI

```bash
gradle testDebugUnitTest
gradle assembleDebug
# APK output: app/build/outputs/apk/debug/app-debug.apk
```
