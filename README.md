# PocketLLM

PocketLLM is a private, offline-first Android AI assistant for running open-weight GGUF language models locally through llama.cpp.

Status: Milestone 1 scaffold. The app builds the Android project, native C++ stub and five-screen UI. Real llama.cpp inference is intentionally not implemented until Milestone 2.

## Milestone 1 contents

- Kotlin + Jetpack Compose app.
- Package name: `com.pocketllm.app`.
- Material 3 premium dark theme.
- Five destinations: Chat, Models, History, Benchmarks, Settings.
- CMake + NDK native library stub: `libpocketllm.so`.
- JNI bridge prepared for llama.cpp.
- No fake AI responses.
- GitHub Actions workflow that builds and uploads a debug APK artifact.

## Toolchain

| Component | Version |
|---|---|
| Android Gradle Plugin | 8.7.3 |
| Gradle | 8.10.2 |
| Kotlin | 2.0.21 |
| KSP | 2.0.21-1.0.28 |
| JDK | 17 |
| compileSdk / targetSdk | 35 |
| Build Tools | 35.0.0 |
| NDK | 26.3.11579264 |
| CMake | 3.22.1 |
| Compose BOM | 2024.12.01 |

## Repository layout

PocketLLM/
├── .github/workflows/android-ci.yml
├── .gitignore
├── LICENSE
├── README.md
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── gradle/libs.versions.toml
├── gradle/wrapper/gradle-wrapper.properties
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── cpp/CMakeLists.txt
        │   ├── cpp/llama_bridge.cpp
        │   ├── java/com/pocketllm/app/
        │   └── res/
        └── test/java/com/pocketllm/app/ExampleUnitTest.kt

## Build with GitHub Actions

1. Upload this project to a new GitHub repository.
2. Push to `main`.
3. Open the Actions tab.
4. Run or wait for `Android CI`.
5. Download the `PocketLLM-debug-apk` artifact.
6. Unzip the artifact on your Android phone and install the APK.

## Build locally

gradle wrapper --gradle-version 8.10.2 --distribution-type bin
chmod +x gradlew
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug

The debug APK will be at:

app/build/outputs/apk/debug/app-debug.apk

## Privacy

Milestone 1 does not perform inference, analytics or model downloads. The `INTERNET` permission is included for future explicit model downloads only.

## Milestone 2 boundary

Milestone 2 will add llama.cpp as a pinned dependency and implement real local GGUF loading and inference. Milestone 1 contains no simulated AI responses.

## Build verification

No local build result is included in this ZIP unless generated separately. A successful GitHub Actions run is the source of truth for build/test status.
