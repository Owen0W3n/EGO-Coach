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


