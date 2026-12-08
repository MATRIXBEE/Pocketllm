cmake_minimum_required(VERSION 3.22.1)

# Inference in an unoptimised llama.cpp build is unusably slow on a phone, so the
# native code is always compiled as Release, including inside the debug APK.
if (NOT CMAKE_BUILD_TYPE OR CMAKE_BUILD_TYPE STREQUAL "Debug")
    set(CMAKE_BUILD_TYPE Release CACHE STRING "" FORCE)
endif()

project(pocketllm LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# ---------------------------------------------------------------------------
# llama.cpp (pinned, see /llama.cpp.pin and /scripts/fetch-llama.sh)
# ---------------------------------------------------------------------------
set(LLAMA_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/llama.cpp)
if (NOT EXISTS ${LLAMA_DIR}/CMakeLists.txt)
    message(FATAL_ERROR
        "llama.cpp source not found at ${LLAMA_DIR}.\n"
        "Run scripts/fetch-llama.sh from the repository root first.")
endif()

# Library only. No tools, examples, tests, server or libcurl.
set(BUILD_SHARED_LIBS     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES  OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER    OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL            OFF CACHE BOOL "" FORCE)

# CPU backend only. GPU backends (Vulkan/OpenCL) stay off until they have been
# validated on real hardware; see README "GPU acceleration".
set(GGML_NATIVE           OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP           OFF CACHE BOOL "" FORCE)  # ggml's own thread pool; no libomp to package
set(GGML_BACKEND_DL       OFF CACHE BOOL "" FORCE)
set(GGML_VULKAN           OFF CACHE BOOL "" FORCE)
set(GGML_OPENCL           OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE        ON  CACHE BOOL "" FORCE)

# Snapdragon 7s Gen 2 = Cortex-A78 + Cortex-A55: ARMv8.2-A with dot-product and
# FP16 arithmetic, no i8mm. Without this flag the NDK targets plain ARMv8.0-A and
# the quantized kernels lose their SDOT fast paths.
if (ANDROID_ABI STREQUAL "arm64-v8a")
    set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
endif()

add_subdirectory(${LLAMA_DIR} llama_build)

# ---------------------------------------------------------------------------
# PocketLLM JNI bridge
# ---------------------------------------------------------------------------
add_library(pocketllm SHARED
    pocketllm_jni.cpp
    utf8_stream.cpp
)

target_include_directories(pocketllm PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})

target_compile_options(pocketllm PRIVATE -Wall -Wextra -fvisibility=hidden)

find_library(log-lib log)
find_library(android-lib android)

target_link_libraries(pocketllm PRIVATE llama ggml ${log-lib} ${android-lib})

# 16 KB page-size compatible (Android 15+ devices).
target_link_options(pocketllm PRIVATE "-Wl,-z,max-page-size=16384")
