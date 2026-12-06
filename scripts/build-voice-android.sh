#!/usr/bin/env bash
# Builds libvoice.so (whisper.cpp) for Android arm64 and drops it into jniLibs.
# whisper.cpp vendors its own ggml with the same target names as llama.cpp's copy, so it gets a
# standalone CMake project; Gradle only packages the result.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
NDK="${ANDROID_NDK_HOME:-${ANDROID_HOME:-$HOME/android-sdk}/ndk/27.2.12479018}"
CM="${CMAKE_BIN:-${ANDROID_HOME:-$HOME/android-sdk}/cmake/3.22.1/bin}"
BUILD_DIR="${BUILD_DIR:-$ROOT/app/build/voice-cmake}"
OUT="$ROOT/app/src/main/jniLibs/arm64-v8a"
"$CM/cmake" -S "$ROOT/app/src/main/cpp/whisper_build" -B "$BUILD_DIR" -G Ninja \
  -DCMAKE_MAKE_PROGRAM="$CM/ninja" \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-29 -DCMAKE_BUILD_TYPE=Release
"$CM/cmake" --build "$BUILD_DIR" --target voice -j "$(nproc 2>/dev/null || echo 4)"
mkdir -p "$OUT"
"$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded \
  "$BUILD_DIR/libvoice.so" -o "$OUT/libvoice.so"
echo "OK -> $OUT/libvoice.so"
