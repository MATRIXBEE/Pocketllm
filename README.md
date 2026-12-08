# PocketLLM

A private, offline-first Android AI assistant. PocketLLM runs open-weight GGUF language
models **on the phone's CPU** through [llama.cpp](https://github.com/ggml-org/llama.cpp).
There are no cloud APIs, no accounts, no analytics and no simulated answers: every reply is
generated locally by the model you load.

> **Build status (2026-12-09).** The existing project was built locally on Windows with JDK 17,
> SDK 35, NDK r27c and the pinned llama.cpp revision. Debug APK assembly, Kotlin compilation,
> all 44 JVM unit tests and lint completed successfully (lint: zero errors, 60 warnings).
> APK signing and 16 KB alignment checks passed. No device or real-model inference test was
> performed. See [the local build report](reports/android-build-2026-12-09.txt) for evidence;
> [TESTING.md](TESTING.md) records the earlier source-authoring verification.

## Features

| Area | What is implemented |
|---|---|
| Inference | llama.cpp **b6700** (pinned commit `3df2244d`), JNI bridge, streaming tokens, stop at any time (also during prompt processing), EOS/stop handling, KV-cache reuse between turns, real timing statistics |
| Chat templates | The template embedded in each GGUF, applied by llama.cpp (Qwen3 → ChatML, Gemma 3 → Gemma). Qwen3 "thinking" toggle reproduces the official `enable_thinking=false` behaviour; reasoning is shown in a collapsible block and stripped from history |
| Chat | Multiple conversations, streaming, stop, regenerate, edit-and-resend, copy, Markdown (headings, lists, tables, quotes, links), syntax-highlighted code with copy button, empty/error states |
| History | Room database, search across titles and messages, rename, delete, export one chat as Markdown or all chats as JSON (Storage Access Framework) |
| Models | Verified catalog (Qwen3 1.7B Q4_K_M recommended, Qwen3 1.7B Q8_0, Gemma 3 1B, Qwen3 4B with memory warning). Resumable background downloads (WorkManager) with %, speed, remaining size, pause/resume/cancel, storage check, SHA-256 verification against Hugging Face's published hash, GGUF header check. Import any `.gguf` via SAF with header + llama.cpp validation and duplicate detection. Load, unload, switch, rename, delete (with confirmation), details, per-model overrides |
| Memory safety | One model resident at a time; switching = stop → free context → free model → load. RAM estimate (weights + KV cache from GGUF metadata) checked before loading; auto-unload on critical memory pressure; out-of-memory errors are reported, not crashes |
| Benchmarks | Real runs on the loaded model: load time, prompt tok/s, generation tok/s, RSS before/peak/after, free RAM, thermal state. Nothing is estimated |
| Settings | Default model, load-on-launch, temperature, top-p, repeat penalty, max output tokens, context length (with memory warnings), CPU threads, thinking mode, system prompt, overheating stop, theme (charcoal / pure black), storage manager, privacy page, about |
| Thermal | Generation stops (and refuses to start) when Android reports severe thermal throttling (optional) |

Defaults follow the brief: context 2048, max output 1024, 4 threads, temperature 0.7, GPU off.

## Target device

Designed for the **Motorola moto g96 5G** (Snapdragon 7s Gen 2, 8 GB RAM). The native library
is built for `arm64-v8a` with `armv8.2-a+dotprod+fp16`, which matches the Cortex-A78/A55 cores
of that chip. Devices whose CPU lacks the dot-product extension (Cortex-A53/A73 era, roughly
pre-2019) are not supported by this build.

## Repository layout

```
.github/workflows/android-ci.yml   tests, lint, debug + release APK, SHA-256 checksums
.github/workflows/release.yml      signed release on tags (secrets only)
llama.cpp.pin                      pinned llama.cpp tag + commit
scripts/fetch-llama.sh             clones the pin and verifies the commit SHA
app/src/main/cpp/                  CMake, JNI bridge, UTF-8 stream decoder
app/src/main/java/com/pocketllm/app/
  inference/   LlamaBridge (JNI), InferenceEngine (single native thread), chat formatting
  chat/        ChatController (generation lifecycle, persistence)
  models/      catalog, GGUF parser, memory estimator, repository, loader, importer
  downloads/   WorkManager worker, download manager
  data/        Room database, DataStore settings, exporter
  benchmarks/  benchmark runner
  system/      memory, storage and thermal readings
  ui/          Compose screens (Chat, Models, History, Benchmarks, Settings, Storage, Privacy)
app/src/test/          JVM unit tests
app/src/androidTest/   on-device tests (real inference, Room, navigation)
tools/native-host-test/  PC-side JNI tests with a fake backend (ASan/UBSan)
```

## Building

Requirements: JDK 17, Android SDK platform 35, build-tools 35.0.0, NDK 27.2.12479018,
CMake 3.22.1, git.

```bash
scripts/fetch-llama.sh          # once; clones llama.cpp b6700 and verifies the commit
./gradlew :app:assembleDebug    # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest :app:lintDebug
```

On Windows, with the SDK components above installed, use PowerShell:

```powershell
.\scripts\build-android.ps1
# For non-default installations:
.\scripts\build-android.ps1 -JdkRoot 'C:\path\to\jdk-17' -SdkRoot 'C:\path\to\Android\Sdk'
```

The script locates Java from `PATH`, sets `JAVA_HOME` for the build, verifies the pinned
llama.cpp checkout (fetching it if absent), and runs configuration, Kotlin compilation,
unit tests, lint and debug APK assembly. It prints the APK's size and SHA-256 checksum.
Local SDK configuration and Gradle downloads are ignored by Git.

The debug build compiles llama.cpp with `-O3` even in debug, because unoptimised inference is
unusably slow. The debug app id is `com.pocketllm.app.debug`, so it can sit next to a release
install.

### Release signing

Release signing is read only from environment variables or `~/.gradle/gradle.properties`:
`POCKETLLM_KEYSTORE_FILE`, `POCKETLLM_KEYSTORE_PASSWORD`, `POCKETLLM_KEY_ALIAS`,
`POCKETLLM_KEY_PASSWORD`. Without them `assembleRelease` produces an unsigned APK. In CI, store
the keystore base64-encoded in the `POCKETLLM_KEYSTORE_BASE64` secret. No keys are in this repo.

## GPU acceleration

Off. The build compiles only the CPU backend. The Snapdragon 7s Gen 2 has an Adreno 710 GPU,
and llama.cpp's Vulkan and OpenCL backends both have open issues with some Adreno drivers
(crashes or wrong output). It should be enabled only after testing on the actual phone.

## Privacy

Internet is used only when you tap Download (Hugging Face). Chats, models and settings stay in
app-private storage and are excluded from cloud backup. See the in-app Privacy page.

## Licenses

PocketLLM: MIT (see LICENSE). llama.cpp: MIT. Models keep their own licenses (Qwen3: Apache 2.0;
Gemma 3: Gemma Terms of Use), shown on each catalog card.
