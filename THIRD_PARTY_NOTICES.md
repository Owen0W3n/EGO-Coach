# Third-Party Notices

EGO Coach incorporates or depends on the projects listed below. Each component remains subject to its own licence and copyright terms. This notice is informational and does not replace the authoritative licence text supplied by each project.

| Component | Use in EGO Coach | Version | Licence | Project source |
| --- | --- | --- | --- | --- |
| AndroidX and Jetpack Compose | Android UI, lifecycle, activity, testing, CameraX, and Media3 integration | See `gradle/libs.versions.toml` | Apache License 2.0 | https://github.com/androidx/androidx |
| Kotlin | Application language and Gradle plugins | 2.2.10 | Apache License 2.0 | https://github.com/JetBrains/kotlin |
| MediaPipe | On-device Pose Landmarker runtime and model integration | Tasks Vision 0.10.26.1 | Apache License 2.0 | https://github.com/google-ai-edge/mediapipe |
| ExecuTorch | On-device exercise-classifier execution with XNNPACK | 1.2.0 | BSD 3-Clause | https://github.com/pytorch/executorch |
| PyTorch and torchvision | Model training/export ecosystem and EfficientNetV2 implementation | Training environment | BSD-style licences | https://github.com/pytorch/pytorch and https://github.com/pytorch/vision |
| sherpa-onnx | Android offline text-to-speech runtime | 1.13.4 | Apache License 2.0 | https://github.com/k2-fsa/sherpa-onnx |
| KittenTTS Nano English | Bundled offline English speech model, voices, tokens, and phonemizer data | `kitten-nano-en-v0_8-int8` | Apache License 2.0 | https://huggingface.co/KittenML/kitten-tts-nano-0.8 |
| JUnit | Local unit testing | 4.13.2 | Eclipse Public License 1.0 | https://github.com/junit-team/junit4 |

## Bundled notices

- The sherpa-onnx AAR origin, version, SHA-256 checksum, and licence are documented in [`app/libs/README.md`](app/libs/README.md).
- The KittenTTS bundle includes its model documentation and licence in [`app/src/main/assets/tts/kitten-nano-en-v0_8-int8`](app/src/main/assets/tts/kitten-nano-en-v0_8-int8).
- Gradle wrapper distribution details and checksum are recorded in [`gradle/wrapper/gradle-wrapper.properties`](gradle/wrapper/gradle-wrapper.properties).

## Original EGO Coach source

The original EGO Coach application source is provided publicly for academic assessment and demonstration. No open-source licence is granted for that original source; all rights are reserved by the author. This restriction does not alter or supersede any third-party licence listed above.
