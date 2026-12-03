# Voice Mobile Controller (Android / Kotlin)

A production-structured Android Studio (Kotlin + Jetpack Compose Material 3) voice-controlled Android assistant supporting **Hindi (`hi-IN`)**, **English (`en-IN` / `en-US`)**, and **Hinglish** commands.

## Features

- **Accessibility Control Engine (`VoiceAccessibilityService`)**:
  - Global navigation: Back, Home, Recents, Notifications, Quick Settings, Lock Screen (API 28+), and Screenshot (API 28+).
  - Screen node inspection: tap UI buttons/items by spoken text, `contentDescription`, or `hintText` (with clickable-ancestor lookup and coordinate gesture fallback).
  - Scrolling (`UP`, `DOWN`, `LEFT`, `RIGHT`) via `ACTION_SCROLL_*` and `dispatchGesture` swipes.
  - Text entry into focused or visible editable fields (`ACTION_SET_TEXT`).
- **Multilingual Voice Recognition & TTS (`VoiceListenerManager` + `VoiceCommandParser` + `TtsFeedbackManager`)**:
  - Android `SpeechRecognizer` supporting Hinglish (`en-IN`), Hindi (`hi-IN`), and English (`en-IN` / `en-US`).
  - Automatic microphone pause while `TextToSpeech` speaks confirmation so the assistant does not trigger on its own voice.
  - Optional continuous listening mode backed by `VoiceForegroundService` (`foregroundServiceType="microphone"`).
- **Device Action Executor (`DeviceActionExecutor` + `AppNameMatcher`)**:
  - Launches installed apps by spoken name, common aliases, or Hindi Devanagari transliteration (`"WhatsApp kholo"`, `"व्हाट्सएप खोलो"`).
  - Media volume up/down/mute/unmute/max via `AudioManager`.
  - Camera flashlight on/off/toggle via `CameraManager`.
  - Quick Settings intents (Wi-Fi, Bluetooth, Accessibility, Display, Sound, Apps, General Settings).
  - Optional **disabled-by-default** Root (`su`) / Shizuku (`rish`) fallback bridge in Settings.
- **Material 3 UI**:
  - **Control tab**: Permission status cards (Microphone, Accessibility Service, Overlay, Battery), animated Big Mic button, Continuous Listen switch, live transcript & intent preview, manual text command tester with quick chips, and execution log.
  - **Commands tab**: Bilingual Hindi / Hinglish / English command reference with one-tap **Try** buttons.
  - **Settings tab**: Language selector, TTS toggle, Continuous Listen toggle, and optional Root/Shizuku bridge configuration.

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
        │       ├── data/AppPreferences.kt
        │       ├── domain/model/
        │       ├── domain/parser/
        │       ├── executor/
        │       ├── service/
        │       ├── ui/
        │       └── voice/
        └── test/java/com/voicemobile/controller/
            ├── VoiceCommandParserTest.kt
            └── AppNameMatcherTest.kt
```

---

## Supported Voice Commands

| Action | English | Hinglish | Hindi |
|---|---|---|---|
| Open app | `open WhatsApp` | `YouTube kholo` | `व्हाट्सएप खोलो` |
| Back | `go back` | `back jao` / `piche jao` | `वापस जाओ` |
| Home | `go home` | `home jao` | `होम जाओ` |
| Recents | `recent apps` | `recent dikhao` | `रीसेंट ऐप्स` |
| Notifications | `open notifications` | `notification kholo` | `नोटिफिकेशन खोलो` |
| Quick Settings | `quick settings` | `quick settings kholo` | `क्विक सेटिंग्स` |
| Screenshot (API 28+) | `take screenshot` | `screenshot lo` | `स्क्रीनशॉट लो` |
| Lock Screen (API 28+) | `lock screen` | `phone lock karo` | `लॉक स्क्रीन` |
| Scroll | `scroll down` / `up` / `left` / `right` | `niche scroll karo` / `upar jao` | `नीचे स्क्रॉल करो` |
| Tap element | `tap search` / `click login` | `submit dabao` / `search pe tap karo` | `सर्च दबाओ` |
| Type text | `type hello world` | `likho namaste` | `लिखो नमस्ते` |
| Volume | `volume up` / `down` / `mute` | `volume badhao` / `awaz kam karo` | `वॉल्यूम बढ़ाओ` |
| Torch | `torch on` / `torch off` | `torch jalao` / `torch band karo` | `टॉर्च ऑन` / `टॉर्च ऑफ` |
| System Settings | `open wifi settings` | `Wi-Fi settings kholo` | `वाईफाई सेटिंग्स` |

---

## Build & Install

### Option 1: GitHub Actions (Automatic Cloud Build)

1. Push this directory as a repository to GitHub (or trigger the `Build Android APK` workflow via **Actions → Run workflow**).
2. The workflow in `.github/workflows/build-apk.yml` runs:
   - `gradle testDebugUnitTest --no-daemon`
   - `gradle assembleDebug --no-daemon`
3. Download the `voice-mobile-controller-debug-apk` artifact from the workflow run summary and install `app-debug.apk` on your Android device (Android 8.0+ / API 26+).

### Option 2: Android Studio / Local CLI

1. Open `voice-mobile-controller` in **Android Studio** (Ladybug or newer with JDK 17 and Android SDK 35 installed).
2. Let Gradle sync using `gradle/libs.versions.toml` and `gradle/wrapper/gradle-wrapper.properties`.
3. Run unit tests:
   ```bash
   gradle testDebugUnitTest
   ```
4. Build and install debug APK onto a connected device:
   ```bash
   gradle installDebug
   ```
   Or build the APK directly:
   ```bash
   gradle assembleDebug
   # Output: app/build/outputs/apk/debug/app-debug.apk
   ```

## First-Time Device Setup

1. Open **Voice Mobile Controller**.
2. Tap **Grant** on the **Microphone** card.
3. Tap **Enable** on the **Accessibility Service** card and turn on **Voice Mobile Controller** in Android Accessibility Settings.
   - *Note for Android 13+ sideloaded APKs*: if Android blocks toggling Accessibility with "Restricted setting", open **App Info → ⋮ (top right) → Allow restricted settings**, then return to Accessibility Settings.
4. *(Optional)* Grant **Battery (Unrestricted)** if using Continuous Listen mode.
