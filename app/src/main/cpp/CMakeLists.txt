cmake_minimum_required(VERSION 3.22.1)
project("native-llm" VERSION 1.0.0 LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(LLAMA_SRC ${CMAKE_CURRENT_LIST_DIR}/llama.cpp)

if(ANDROID_ABI STREQUAL "arm64-v8a")
    # ARMv8.2 dotprod + fp16: safe on 2018+ arm64 devices, large speedup for llama.cpp
    add_compile_options(-march=armv8.2-a+dotprod+fp16)
    add_link_options(-Wl,-z,max-page-size=16384)
    set(GGML_SYSTEM_ARCH "ARM")
    set(GGML_CPU_KLEIDIAI ON)
    set(GGML_OPENMP ON)
endif()

# GPU (Vulkan) backend is intentionally not built; see README. Re-enable via GGML_VULKAN upstream.

add_subdirectory(${LLAMA_SRC} build-llama)

add_library(native-llm SHARED native_llm.cpp)

target_compile_definitions(native-llm PRIVATE
        GGML_SYSTEM_ARCH=${GGML_SYSTEM_ARCH}
        GGML_CPU_KLEIDIAI=$<BOOL:${GGML_CPU_KLEIDIAI}>
        GGML_OPENMP=$<BOOL:${GGML_OPENMP}>)

target_include_directories(native-llm PRIVATE
        ${LLAMA_SRC}
        ${LLAMA_SRC}/include
        ${LLAMA_SRC}/common
        ${LLAMA_SRC}/ggml/include
        ${LLAMA_SRC}/ggml/src)

target_link_libraries(native-llm
        llama
        llama-common
        android
        log)

# Wireless-debugging pairing (SPAKE2 + AES-GCM through BoringSSL), see core/adb/AdbPairingClient.kt
find_package(boringssl REQUIRED CONFIG)
add_library(adbpair SHARED adb_pairing.cpp)
target_link_libraries(adbpair log boringssl::crypto_static)
