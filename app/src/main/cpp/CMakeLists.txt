cmake_minimum_required(VERSION 3.22.1)
project(framecraft_py LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Compile PocketPy v2.2.0 (MIT License) with watchdog enabled & OS/filesystem disabled for sandbox safety
add_library(pocketpy_core STATIC
    pocketpy/pocketpy.c
)

target_include_directories(pocketpy_core PUBLIC
    ${CMAKE_CURRENT_SOURCE_DIR}/pocketpy
)

target_compile_definitions(pocketpy_core PUBLIC
    PK_ENABLE_WATCHDOG=1
    PK_ENABLE_OS=0
    PK_ENABLE_THREADS=0
    PK_ENABLE_DETERMINISM=0
)

target_compile_options(pocketpy_core PRIVATE
    -O2
    -fvisibility=hidden
    -Wno-unused-parameter
    -Wno-unused-function
    -Wno-sign-compare
)

# JNI Shared Library: libframecraft_py.so (PocketPy v2.2.0 + C++17 Zero-Copy Pixel Turbo Engine)
add_library(framecraft_py SHARED
    pocketpy_jni.cpp
    pixel_turbo_jni.cpp
)

set_source_files_properties(pixel_turbo_jni.cpp PROPERTIES
    COMPILE_OPTIONS "-O3;-Wall;-Wextra;-Werror;-fvisibility=hidden"
)

target_link_libraries(framecraft_py PRIVATE
    pocketpy_core
    jnigraphics
    log
    m
)

target_compile_options(framecraft_py PRIVATE
    -O2
    -Wall
    -Wextra
    -Wno-unused-parameter
    -fvisibility=hidden
)

# Android 15+ 16 KB ELF page alignment requirement (0x4000) across arm64-v8a, armeabi-v7a, x86_64
target_link_options(framecraft_py PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,-z,common-page-size=16384"
)
