cmake_minimum_required(VERSION 3.22)
project(voicestt C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# whisper.cpp vendors its own ggml. It cannot share a CMake project with llama.cpp's copy
# (identical target names: ggml / ggml-base / ggml-cpu), so this is a standalone build whose
# only product is libvoice.so, dropped into jniLibs and packaged by Gradle.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)

add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../whisper.cpp ${CMAKE_CURRENT_BINARY_DIR}/whisper)

add_library(voice SHARED voice_jni.cpp)
target_link_libraries(voice PRIVATE whisper)
target_compile_options(voice PRIVATE -O3 -fvisibility=hidden -ffunction-sections -fdata-sections)
# Keep every ggml symbol private so this copy can coexist with llama.cpp's ggml in one process.
target_link_options(voice PRIVATE
    -Wl,-Bsymbolic
    -Wl,--exclude-libs,ALL
    -Wl,--gc-sections
    -Wl,-z,max-page-size=16384)
