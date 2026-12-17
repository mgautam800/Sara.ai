# SARA Ultimate V2.0 — Bug Report, Architecture & Android 15 Verification Notes

## 1. Root Causes Identified in Existing Project (V1 -> V2)

### A. Background Listening & Service Reliability Failures
1. **Missing Foreground Service (`FOREGROUND_SERVICE_MICROPHONE`)**: V1 had no `Service` class and no `foregroundServiceType="microphone"` declaration in `AndroidManifest.xml`, so any listening stopped immediately when the Activity went into the background on Android 14/15.
2. **No Single-Session Audio Mutex**: Microphone consumers lacked mutual exclusion, risking `AudioRecord` / `SpeechRecognizer` conflicts (`ERROR_RECOGNIZER_BUSY` / silent audio drop). Fixed via `SaraAudioSessionManager` + `Mutex` (`MicSessionOwner.WAKE_WORD` vs `MicSessionOwner.SPEECH_RECOGNIZER`).
3. **Unsafe Restart & Boot Behavior**: No `SaraBootReceiver` or `SaraServiceHealthMonitor` existed. V2 implements `START_NOT_STICKY` in `SaraForegroundService` (preventing Android 14/15 `ForegroundServiceStartNotAllowedException` crash loops) and `SaraBootReceiver` showing a safe boot notification instead of illegally starting microphone recording silently from boot.
4. **Nothing Phone 1 / Android 15 Battery Guidance Missing**: Added `BatteryOptimizationScreen.kt` with shortcuts to App Info, Battery Optimization list, Background Data, and Notifications plus honest OS boundary guidance.

### B. Screenshot Command Refusal (`"SARA screenshot lo"`)
1. **Unclassified Native Intent**: V1 `AndroidDeviceActionExecutor` did not recognize screenshot phrases (`"SARA screenshot lo"`, `"screen ka photo lo"`, `"current screen capture karo"`, `"is screen ko save karo"`, `"take a screenshot"`).
2. **Forwarded to Chatbot**: Because it fell through to `FirebaseOnlineAiProvider` (Gemini text model), Gemini accurately replied that a text AI cannot take phone screenshots.
3. **Fixed in V2**: `CommandClassifier` classifies all screenshot variants to `CommandIntentType.SCREENSHOT` BEFORE any AI routing; `IntentRouter` triggers `ScreenCaptureManager.requestUserConsentForScreenshot(...)`, which launches Android's `MediaProjectionManager.createScreenCaptureIntent()` -> starts `SaraMediaProjectionService` (`foregroundServiceType="mediaProjection"`) -> captures single frame via `VirtualDisplay` + `ImageReader` -> writes real PNG into `MediaStore` `Pictures/SARA` via `ScreenshotRepository` -> renders preview card in chat + `ScreenshotViewer` gallery. Success is only reported when a non-empty PNG is actually persisted.

---

## 2. Android 15 OS Process & Lifecycle Boundaries (Honest Behavior Matrix)

| OS Event | Actual Android 15 Behavior in SARA V2.0 |
|---|---|
| **App minimized / screen locked** | `SaraForegroundService` stays alive with persistent notification while microphone permission is granted and `Pause`/`Stop` is not triggered (subject to Nothing OS battery policy). |
| **App swiped from Recents** | Foreground service may continue briefly or be stopped depending on Nothing OS / Android 15 policy; `START_NOT_STICKY` prevents illegal background FGS restart crashes. |
| **OS killed process for RAM** | Process ends cleanly; persistent Room database (`conversations`, `memories`, `execution_history`) and DataStore preferences remain intact when reopened. |
| **User tapped Force Stop** | **Android permanently blocks all services, jobs, alarms, and `BOOT_COMPLETED` receivers** until the user manually opens SARA again. SARA never attempts to bypass Force Stop. |
| **Device rebooted** | `SaraBootReceiver` checks `notifyOnBoot` preference and posts a notification inviting the user to tap and start Voice Mode (Android prohibits silent background mic start from `BOOT_COMPLETED`). |
| **App Data Cleared** | Room database, DataStore preferences, and exported cache files are wiped by Android; `Pictures/SARA` MediaStore screenshots remain in user Pictures folder unless deleted. |
| **App Uninstalled** | All app binaries, Room DB, and private app files are removed by Android. |

---

## 3. Verification Commands

Compile APK:
```bash
./gradlew :app:assembleDebug
```

Run Unit + Robolectric Tests (offline container cache):
```bash
JAVA_TOOL_OPTIONS="-Drobolectric.offline=true -Drobolectric.dependency.dir=/home/appuser/.m2/repository/org/robolectric/android-all-instrumented/16-robolectric-13921718-i7" ./gradlew :app:testDebugUnitTest
```
