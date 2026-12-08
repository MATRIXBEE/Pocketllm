# PocketLLM testing report

Date: 9 December 2026. Environment: Linux x86-64 sandbox with JDK 21, g++ 13, clang 18 and the
Kotlin 2.0.21 compiler. **No Android SDK, NDK, Google Maven or Maven Central access, and no
device.** Full log: [`reports/local-verification.log`](reports/local-verification.log).

## Summary

| | Result |
|---|---|
| Debug APK built | **No.** Android SDK, NDK and dependency repositories were blocked in this environment. Build via the included GitHub Actions workflow |
| Release APK built | No (same reason; also needs signing secrets) |
| JVM unit tests (pure logic) | **37 / 37 passed** |
| Native + engine host tests (ASan + UBSan) | **14 / 14 passed**, utf8 tests passed, 0 sanitizer findings |
| JNI bridge compile (clang++ `-Wall -Wextra -Werror`) | **Passed** against the b6700 declarations |
| Kotlin syntax check, all 58 files | **0 syntax errors** (type-checking of Android/Compose code needs the SDK, so it happens in CI) |
| On-device tests | **Not run.** No phone available. Instructions below |

## What was verified here

**Pinned engine API.** Every llama.cpp function and struct field the bridge uses was checked
against `include/llama.h` at commit `3df2244df40c67dfd6ad548b40ccc507a066af2b` (tag b6700),
including `llama_memory_seq_rm` semantics and `llama_decode` return codes. Chat-template
detection (`<|im_start|>` → ChatML for Qwen3, `<start_of_turn>` → Gemma) was checked in
`src/llama-chat.cpp` at the same commit. The host mock header reproduces those declarations.

**Catalog.** All four catalog entries were checked against the Hugging Face API: repositories
public and ungated, exact byte sizes, licenses (Apache 2.0 / Gemma).

**JVM unit tests (37):** chat formatting and Qwen3 reasoning split (complete, streaming,
empty no-think block, closing-tag-only), history trimming to the context budget, stats maths,
catalog integrity, GGUF parser on synthetic v3 headers (metadata, arrays skipped, wrong magic,
empty file, version 1, truncated file, missing architecture), KV-cache memory estimate,
Markdown blocks/inline/tables/unterminated fences, code highlighter, byte/time formatting,
SHA-256 extraction from `X-Linked-Etag`, speed/ETA, storage margin, Markdown/JSON export
escaping.

**Host JNI tests (14)** use the real `pocketllm_jni.cpp`, `LlamaBridge.kt` and
`InferenceEngine.kt` with a scripted fake backend:
library loads and every `external` resolves; load → info → template → count → generate →
unload; emoji and Devanagari split across tokens arrive as valid UTF-8; second turn reuses the
KV prefix and evaluates only new tokens; stop from the listener; stop from another thread
mid-generation; exception thrown in the listener propagates and the session survives; prompt
larger than the context is rejected; failed and cancelled loads throw instead of crashing;
50× load/generate/unload leaves zero live native objects; vocab-only validation; engine model
switch frees the old model first; unload during active generation stops and frees.

## What still has to be verified (on CI and on the phone)

| Test (brief §12) | How | Status |
|---|---|---|
| Kotlin/Compose compiles, Room KSP, lint | `android-ci.yml` | Pending first CI run |
| llama.cpp b6700 compiles with NDK r27c for arm64 | `android-ci.yml` | Pending first CI run |
| Unit tests incl. `DeviceParsingTest`, `ExampleUnitTest` | `./gradlew testDebugUnitTest` | Pending (2 Android-classpath tests not run here) |
| App launches; all five destinations open | `NavigationTest` (androidTest) | Pending device |
| Room persistence, search, cascade, crash recovery | `DatabaseTest` (androidTest) | Pending device |
| Native library loads on device | `RealInferenceTest.nativeLibraryLoads` | Pending device |
| GGUF loads, tokenization, template, real text ("Paris"), streaming | `RealInferenceTest.loadTemplateGenerateUnload` | Pending device + model |
| Stop generation | `RealInferenceTest.stopInterruptsGeneration` | Pending device + model |
| Repeated load/unload, RSS growth < 150 MB | `RealInferenceTest.repeatedLoadUnloadDoesNotLeak` | Pending device + model |
| Download, resume, SHA-256 verify | Manual (below) | Pending device |
| Import via SAF | Manual | Pending device |
| Model switching | Manual + engine host test | Host part passed |
| Airplane-mode chat, history offline | Manual | Pending device |
| Load time, tok/s, memory, thermal on moto g96 | In-app Benchmarks tab | Pending device. No numbers are claimed |

### Running the device tests

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb push Qwen3-1.7B-Q4_K_M.gguf /sdcard/Android/data/com.pocketllm.app.debug/files/test-model.gguf
./gradlew connectedDebugAndroidTest
# results: app/build/reports/androidTests/connected/index.html
```
Without the pushed model, the three model tests are skipped, not failed.

### Manual acceptance checklist (brief §17)

1. Install the APK; open the app.
2. Models → Download: the four models show size, license, repository and a memory fit badge.
3. Download Qwen3 1.7B. Pause at ~30 %, resume, confirm it continues from the same byte.
   Completion shows *Installed* (SHA-256 verified).
4. Load; Chat; ask a question; observe streaming; tap Stop mid-reply; tap Regenerate; edit
   your message and resend.
5. Close and reopen the app; History shows the conversation; open it.
6. Download Gemma 3 1B; switch models from the chat header (the old model is freed first).
7. Airplane mode on; force-close; reopen; load; chat. Replies continue.
8. Benchmarks → Run; record load time, prompt and generation tok/s, peak RSS and thermal state.

## Known limitations

- No APK was produced in this environment; the first CI run is the first real compile of the
  Android code and of llama.cpp with the NDK. Fix-ups may be needed after that run.
- CPU only. GPU (Vulkan/OpenCL on Adreno 710) is intentionally disabled until device-tested.
- arm64 devices without the ARMv8.2 dot-product extension are not supported by this build.
- Imports copy the file into app storage, so they temporarily need free space equal to the file.
- Qwen3 4B Q4_K_M needs about 3 GB of free RAM; on an 8 GB phone it may be refused or killed by
  Android when other apps are open.
- Hugging Face file revisions are taken from `main`; integrity is enforced by the hash that
  Hugging Face publishes at download time, not by a hash frozen in the app.
- The Markdown renderer is intentionally lightweight (no nested lists, images or LaTeX).
- Context beyond the window is handled by dropping the oldest turns, not by summarisation.
