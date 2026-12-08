#!/usr/bin/env bash
# Builds the real JNI bridge against a fake llama backend and runs HostBridgeTest.
# Requires: g++ or clang++, a JDK, Kotlin 2.0.x compiler (KOTLINC), kotlin-stdlib and junit jars.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"; ROOT="$HERE/../.."; CPP="$ROOT/app/src/main/cpp"
OUT="${OUT:-/tmp/pocketllm-host-test}"; mkdir -p "$OUT/lib" "$OUT/classes"
JINC="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(which javac || which java)")")")}/include"
CXX="${CXX:-clang++}"
$CXX -std=c++17 -O1 -g -Wall -Wextra -Werror -fPIC -shared -fsanitize=address,undefined -fno-omit-frame-pointer \
  -I"$HERE/mock" -I"$CPP" -I"$JINC" -I"$JINC/linux" \
  "$CPP/pocketllm_jni.cpp" "$CPP/utf8_stream.cpp" "$HERE/fake_llama.cpp" -o "$OUT/lib/libpocketllm.so"
$CXX -std=c++17 -Wall -Wextra -Werror -I"$CPP" "$HERE/utf8_test.cpp" "$CPP/utf8_stream.cpp" -o "$OUT/utf8_test"
"$OUT/utf8_test"
: "${KOTLINC:?set KOTLINC to a kotlinc command}"; : "${TEST_CP:?set TEST_CP to kotlin-stdlib + junit + hamcrest + kotlinx-coroutines-core-jvm jars}"
INF="$CPP/../java/com/pocketllm/app/inference"
$KOTLINC -cp "$TEST_CP" -d "$OUT/classes" "$HERE/stubs/android/util/Log.kt" "$INF/LlamaBridge.kt" "$INF/InferenceEngine.kt" \
  "$INF/ChatFormat.kt" "$INF/GenerationTypes.kt" "$HERE/HostBridgeTest.kt" "$HERE/EngineHostTest.kt"
ASAN_LIB="$($CXX -print-file-name=libclang_rt.asan-x86_64.so 2>/dev/null || true)"
[[ -f "$ASAN_LIB" ]] || ASAN_LIB="$($CXX -print-file-name=libasan.so)"
LD_PRELOAD="$ASAN_LIB" ASAN_OPTIONS=detect_leaks=1:handle_segv=0:allow_user_segv_handler=1 \
  LSAN_OPTIONS=suppressions="$HERE/lsan.supp":print_suppressions=0 \
  java -Djava.library.path="$OUT/lib" -cp "$OUT/classes:$TEST_CP" org.junit.runner.JUnitCore HostBridgeTest EngineHostTest
