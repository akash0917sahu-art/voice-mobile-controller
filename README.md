# JARVIS Voice Mobile Controller (Android / Kotlin)

A production-structured Android Studio (Kotlin + Jetpack Compose Material 3) multilingual conversational voice assistant supporting **Hindi (`hi-IN`)**, **English (`en-IN` / `en-US`)**, and **Hinglish** with automatic language detection, context-aware conversations, natural TTS, and honest verified execution.

## Key Capabilities

- **AI Brain 12-Stage Pipeline (`ConversationManager` + `SemanticIntentAnalyzer` + `HttpLlmIntentClassifier`)**:
  - `Voice Input → Speech Recognition → Language Detection → Context Analysis → Intent Detection → Entity Extraction → Missing Information Detection → Action Planning → Permission Check → Execution → Result Verification → Voice Response`.
  - Runs fast **Local Semantic NLU** offline with phonetic/STT correction (`wattsapp` → `whatsapp`, `utube` → `youtube`, etc.), plus optional **Gemini AI LLM** fallback in Settings.
- **3-Language Support & Auto-Detection (`LanguageDetector`)**:
  - Understands Hindi, English, Hinglish, Romanized Hindi, mixed sentences, and casual everyday phrasings; automatically responds in the user's detected language.
- **Natural Human-Like TTS (`TtsFeedbackManager`)**:
  - Selects high-quality `hi-IN` / `en-IN` / `en-US` voices per response language, avoids consecutive duplicate announcements, and supports **adjustable Voice Speed (`0.75x`–`1.5x`) and Voice Volume (`20%`–`100%`)** in Settings.
  - Automatically pauses speech recognition while speaking so JARVIS never triggers on its own voice.
- **Smart WhatsApp, Duplicate Contacts & Context Memory**:
  - Multi-turn context memory: remembers pending recipient, pending message body, and confirmation state (`Haan`, `Yes`, `Bhej do`, `Nahi`, `Cancel karo`, `Ruko`).
  - Handles **duplicate contacts** cleanly by asking the user which contact to pick (`1`, `2`, or full name).
  - Requires confirmation before opening WhatsApp/sending, and never claims a message was sent unless Accessibility verifies the composer cleared.
  - Preserves pending conversation context on misunderstandings and asks a short clarification question.
- **Universal App Control & Honest Status (`DeviceActionExecutor` + `VoiceAccessibilityService`)**:
  - Open/close supported apps, search inside apps (`"YouTube pe lofi search karo"`), check real **Battery** (`BatteryManager`), **Contacts**, **Live Weather** (`Open-Meteo`), **Time**, **Smart Calling** (`CallStateMonitor`), global navigation, UI tap/scroll/type, volume, torch, and Settings shortcuts.
- **Command Learning (`CommandAliasStore`)**:
  - Teach JARVIS custom phrases in Settings mapped only to safe allowlisted built-in actions.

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
