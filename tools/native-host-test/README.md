# Native host tests (PC only)

Runs the **real** `pocketllm_jni.cpp`, `LlamaBridge.kt` and `InferenceEngine.kt` on a Linux PC
against `fake_llama.cpp`, a deterministic stand-in for the llama.cpp functions the bridge calls.
The fake returns scripted text; it is **not** a model and nothing here tests inference quality.

What it does verify: JNI names/signatures match between Kotlin and C++, UTF-8 streaming of split
multi-byte characters, KV-cache prefix reuse, stop from another thread, listener exceptions,
over-length prompts, failed loads, repeated load/unload with no leaked native objects, and that
the engine releases the old model before loading a new one. Built with AddressSanitizer + UBSan.

    L=/path/to/gradle/lib   # kotlin-stdlib, junit, kotlinx-coroutines-core-jvm
    CXX=g++ KOTLINC=kotlinc \
    TEST_CP=$L/kotlin-stdlib-2.0.21.jar:$L/junit-4.13.2.jar:$L/hamcrest-core-1.3.jar:$L/kotlinx-coroutines-core-jvm-1.6.4.jar \
    ./run.sh

`mock/llama.h` reproduces only the declarations used, copied from the pinned b6700 header.
Real inference is tested on the device by `app/src/androidTest` (see TESTING.md).
