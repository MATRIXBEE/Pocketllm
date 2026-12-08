# Changelog

## 1.0.0 (versionCode 2)

Built on the uploaded Milestone 1 scaffold (package, theme, five-destination navigation and
toolchain kept). Git history in the bundle shows each milestone as a commit.

### Milestone 1 – Foundation
- Kept AGP 8.7.3, Gradle 8.10.2, Kotlin 2.0.21, KSP, Compose BOM 2024.12.01, Room, DataStore,
  WorkManager. Added the Gradle wrapper (gradlew + jar) instead of generating it in CI.
- NDK 26.3 → 27.2.12479018 (r27c LTS) for 16 KB page-size support on Android 15+.
- Native code is always compiled optimised, including in the debug APK.
- Release signing from environment/secrets only; debug app id suffix `.debug`.

### Milestone 2 – Native inference
- llama.cpp pinned to b6700 / `3df2244d` via `llama.cpp.pin` + `scripts/fetch-llama.sh`
  (commit verified). CPU-only, ARMv8.2 dotprod+fp16, no curl/tools/examples.
- New JNI bridge: load with progress and cancel, model info, chat template, token counting,
  streaming generation with UTF-8-safe chunks, stop via atomic flag and llama abort callback,
  KV prefix reuse, statistics, vocab-only validation, cleanup. All errors become Java
  exceptions.
- `InferenceEngine`: single dedicated inference thread, mutex-serialised, one model resident.

### Milestone 3 – Chatbot
- Chat UI with streaming, stop, regenerate, edit, copy, Markdown and highlighted code, Qwen3
  reasoning block, thinking toggle, empty/loading/error states, model switcher sheet.
- `ChatController`: app-scoped generation that survives tab switches, periodic saves, recovery
  of interrupted replies, thermal stop, context-window trimming.
- Room schema: conversations, messages, models, benchmarks, downloads.

### Milestone 4 – Model manager
- Verified catalog, resumable WorkManager downloads with foreground notification, SHA-256 and
  GGUF verification, storage checks, pause/resume/cancel.
- SAF import with header parsing, hashing, duplicate detection and llama.cpp validation.
- Load/unload/switch/rename/delete/details/default/per-model overrides; memory pre-check.

### Milestone 5 – Advanced
- Settings (generation, performance, appearance, data, about), Storage and Privacy screens.
- Benchmarks from real runs only; RSS sampling; results stored in Room.
- History search, rename, delete, Markdown/JSON export.

### Milestone 6 – QA
- 37 JVM unit tests, 14 host JNI/engine tests under ASan/UBSan, 4 instrumented test classes.
- CI: wrapper validation, SDK/NDK/CMake install, pinned llama.cpp fetch with cache, native unit
  test, unit tests, lint, debug + release APKs, native library presence check, SHA-256 sums,
  artifacts. Separate tag-triggered release workflow.
