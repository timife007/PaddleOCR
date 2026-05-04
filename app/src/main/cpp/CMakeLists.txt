cmake_minimum_required(VERSION 3.10)
project(paddleocr_native LANGUAGES CXX)

# ─────────────────────────────────────────────────────────────────────
# Vendored dependency paths
# ─────────────────────────────────────────────────────────────────────
# CMakeLists.txt lives at: app/src/main/cpp/
# Project root is 4 levels up.
set(PROJECT_ROOT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../..")
set(PaddleLite_DIR   "${PROJECT_ROOT_DIR}/third_party/PaddleLite")
set(OpenCV_DIR       "${PROJECT_ROOT_DIR}/third_party/OpenCV/sdk/native/jni")
set(JNI_LIBS_DIR     "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}")

# ─────────────────────────────────────────────────────────────────────
# PaddleLite — prebuilt shared library (lives in jniLibs/, ships in APK)
# ─────────────────────────────────────────────────────────────────────
include_directories(${PaddleLite_DIR}/cxx/include)

add_library(paddle_light_api_shared SHARED IMPORTED)
set_target_properties(paddle_light_api_shared PROPERTIES
        IMPORTED_LOCATION ${JNI_LIBS_DIR}/libpaddle_light_api_shared.so)

# ─────────────────────────────────────────────────────────────────────
# OpenCV — prebuilt static libraries, baked into libNative.so at link time
# ─────────────────────────────────────────────────────────────────────
find_package(OpenCV REQUIRED)
include_directories(${OpenCV_INCLUDE_DIRS})

# ─────────────────────────────────────────────────────────────────────
# Compiler / linker flags (size + speed optimization, dead code stripping)
# ─────────────────────────────────────────────────────────────────────
set(CMAKE_CXX_FLAGS
        "${CMAKE_CXX_FLAGS} -ffast-math -Ofast -Os \
         -fvisibility=hidden -fvisibility-inlines-hidden \
         -fdata-sections -ffunction-sections")

set(CMAKE_SHARED_LINKER_FLAGS
        "${CMAKE_SHARED_LINKER_FLAGS} -Wl,--gc-sections -Wl,-z,nocopyreloc")

# ─────────────────────────────────────────────────────────────────────
# Build libNative.so from every .cpp in this directory
# ─────────────────────────────────────────────────────────────────────
aux_source_directory(. SOURCES)
add_library(Native SHARED ${SOURCES})

find_library(log-lib log)

target_link_libraries(Native
        paddle_light_api_shared   # prebuilt .so (link-time reference)
        ${OpenCV_LIBS}            # OpenCV static .a files
        GLESv2 EGL                # Android system OpenGL ES
        jnigraphics               # AndroidBitmap_lockPixels (used by native.h)
        ${log-lib})               # Android logging
