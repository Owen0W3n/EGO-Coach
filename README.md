# EGO Coach

EGO Coach is an offline-first Android fitness coaching prototype developed as a final-year project. It combines on-device exercise recognition, MediaPipe pose analysis, deterministic coaching rules, repetition counting, uploaded-video analysis, offline voice guidance, and a daily workout checklist in one Kotlin and Jetpack Compose application.

> **Academic prototype:** EGO Coach is not a medical device, an injury-prevention system, or a replacement for a qualified trainer. Exercise carefully and stop if you experience pain or discomfort.

## Download and install

The easiest way to try the final prototype is to download the APK from the [latest GitHub Release](../../releases/latest).

Device requirements:

- Android 7.0 (API 24) or later
- A 64-bit ARM Android device (`arm64-v8a`)
- Approximately 180 MB of storage for the APK, plus installation space
- A camera for Live Tracker
- No Wi-Fi or cloud account is required after installation

Installation:

1. Open the latest Release and download `EGO-Coach-FYP-v1.0.0-arm64-debug.apk`.
2. If Android asks for permission, enable **Install unknown apps** for the browser or file manager used to open the APK.
3. Open the downloaded APK and select **Install**.
4. Launch **EGO Coach** and grant camera permission when using Live Tracker.

The distributed APK is debug-signed for academic prototype evaluation. It is not a Google Play production release.

## Main functions

### Real-time tracker

Live Tracker uses the front camera, CameraX, the deployed EfficientNetV2-S classifier, and MediaPipe Pose Landmarker.

- **Auto recognition:** The app samples 16 frames across approximately 1.5 seconds. The first non-unknown prediction locks the exercise, stops further CNN inference, and starts the corresponding repetition counter when a profile is available.
- **Chosen exercise:** Select one of the 22 exercises before starting. The app bypasses CNN classification, applies that exercise's MediaPipe coaching rules immediately, and counts repetitions where supported.
- **Repetition display:** Supported cyclic exercises show their count inside the camera preview. Plank uses continuous hold time instead of repetitions.
- **Voice coaching:** Offline KittenTTS guidance is available only in Chosen exercise mode, where the intended coaching rule set is known. Android TextToSpeech remains a fallback if local synthesis cannot start promptly.
- **Optional recording:** A live session can be saved locally when recording is supported by the device.

### Workout analyzer

Workout Analyzer accepts a video stored on the device.

- **Auto recognition:** Samples 16 timestamps across the clip and reports the dominant exercise and confidence.
- **Chosen exercise feedback:** Applies the selected exercise's MediaPipe coaching rules throughout the video and returns a concise issue summary plus a timestamped feedback timeline.
- Uploaded video remains on the phone and is not sent to a server.

### Workout planner

Workout Planner is independent from recognition and coaching.

- Add any of the 22 model-supported exercises.
- Add a custom name through **Other exercise**.
- Tick exercises as completed or delete them.
- Restore the checklist during the same local day and begin with an empty plan on the next day.

## Recognition classes

The deployed classifier supports 22 labels:

`barbell biceps curl`, `bench press`, `chest fly machine`, `deadlift`, `decline bench press`, `hammer curl`, `hip thrust`, `incline bench press`, `lat pulldown`, `lateral raises`, `leg extension`, `leg raises`, `plank`, `pull up`, `push up`, `romanian deadlift`, `russian twist`, `shoulder press`, `squat`, `t bar row`, `tricep dips`, and `tricep pushdown`.

Repetition or hold-time profiles currently cover 16 labels: 15 cyclic exercises and plank. Unsupported labels can still be recognized and selected for coaching, but they do not display a repetition total.

## On-device architecture

```text
Camera or uploaded video
        |
        +--> EfficientNetV2-S / ExecuTorch / XNNPACK --> exercise label
        |
        +--> MediaPipe Pose Landmarker --> landmarks --> geometric features
                                                   --> exercise rules
                                                   --> one prioritized cue
                                                   --> rep or hold state
        |
        +--> Jetpack Compose UI
        +--> KittenTTS through sherpa-onnx (chosen live coaching only)
```

Core technologies:

- Kotlin, Jetpack Compose, Material 3, lifecycle ViewModel
- CameraX and Android Media3
- EfficientNetV2-S exported for ExecuTorch 1.2.0 with XNNPACK
- MediaPipe Tasks Vision Pose Landmarker 0.10.26.1
- KittenTTS Nano English through sherpa-onnx 1.13.4
- SharedPreferences for the same-day workout checklist

The classifier, pose model, speech model, voice embeddings, tokenizer data, phonemizer data, and native arm64 speech runtime are bundled with the application.

## Build from source

Prerequisites:

- Android Studio with Android SDK 36 installed
- JDK 17
- Git
- An `arm64-v8a` physical device or compatible environment for full speech testing

Build steps:

1. Clone the repository.
2. Open the repository root in Android Studio.
3. Allow Android Studio to create the machine-specific `local.properties` file and complete Gradle synchronization.
4. Select an arm64 Android device and run the `app` configuration.

Command-line verification on Windows:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --no-daemon
```

On macOS or Linux:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --no-daemon
```

The generated APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

The repository is intentionally large because all inference assets are committed directly so a normal clone can build the fully offline prototype without Git LFS or a separate model download.

## Privacy and offline behavior

- Camera frames and uploaded videos are processed on the device.
- Exercise classification and MediaPipe pose estimation run locally.
- KittenTTS normally synthesizes coaching audio locally without Wi-Fi.
- Planner items are stored locally in application preferences.
- The manifest removes transitive Internet and network-state permissions.

## Known limitations

- Auto recognition locks the first non-unknown prediction until the session is restarted, so an early misclassification can persist.
- Recognition reliability varies across classes, particularly visually similar bench-press variants and low-support classes.
- Coaching uses fixed two-dimensional landmark geometry and cannot account fully for depth, load, mobility, anthropometry, or every safe technique variation.
- Repetition counting covers 16 of the 22 labels and uses heuristic thresholds that still require broader expert-labelled validation.
- Voice coaching is limited to Chosen exercise Live Tracker mode and the bundled English voices.
- The offline speech runtime increases APK size and can fall back to Android speech on slower devices.
- The current planner is a same-day checklist rather than an automatic personalized training programme.
- The prototype has not undergone clinical validation or a completed large-scale user study.

## Verification status

The final source snapshot was verified with:

- `:app:testDebugUnitTest`
- `:app:assembleDebug`
- `:app:lintDebug`

Physical-device testing was also used during development to validate CameraX, MediaPipe, repetition counting, local KittenTTS execution, and Android speech fallback behavior.

## Documentation

- [Coaching methodology and exercise rule catalogue](docs/COACHING_RULES.md)
- [Bundled sherpa-onnx runtime information](app/libs/README.md)
- [Bundled KittenTTS model information](app/src/main/assets/tts/kitten-nano-en-v0_8-int8/README.md)
- [Third-party notices](THIRD_PARTY_NOTICES.md)

## Rights and third-party software

This public repository is supplied for academic assessment and demonstration. No open-source licence is granted for the original EGO Coach source code; all rights are reserved by the author. Bundled and referenced third-party components remain governed by their respective licences. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
