cmake_minimum_required(VERSION 3.22.1)

project(pocketllm LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# Milestone 1 builds a stub shared library.
# Milestone 2 will add llama.cpp as a pinned git submodule and link against it:
#
#   add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/third_party/llama.cpp llama_build)
#   target_link_libraries(pocketllm PRIVATE llama ggml)

add_library(pocketllm SHARED
    llama_bridge.cpp
)

find_library(log-lib log)

target_link_libraries(pocketllm PRIVATE ${log-lib})
