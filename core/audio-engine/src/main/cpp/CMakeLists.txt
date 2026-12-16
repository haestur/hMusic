cmake_minimum_required(VERSION 3.22.1)

project(haudio_engine LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

find_package(oboe REQUIRED CONFIG)
find_library(log-lib log)
find_library(android-lib android)
find_library(z-lib z)
find_library(m-lib m)

set(FFMPEG_PREBUILT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../third_party/prebuilt/${ANDROID_ABI}")
if(NOT EXISTS "${FFMPEG_PREBUILT_DIR}/lib/libavformat.a")
    message(FATAL_ERROR "Prebuilt FFmpeg not found at ${FFMPEG_PREBUILT_DIR}. Run scripts/build_native_deps.sh first.")
endif()

add_library(ffmpeg_avformat STATIC IMPORTED)
set_target_properties(ffmpeg_avformat PROPERTIES IMPORTED_LOCATION "${FFMPEG_PREBUILT_DIR}/lib/libavformat.a")

add_library(ffmpeg_avcodec STATIC IMPORTED)
set_target_properties(ffmpeg_avcodec PROPERTIES IMPORTED_LOCATION "${FFMPEG_PREBUILT_DIR}/lib/libavcodec.a")

add_library(ffmpeg_swresample STATIC IMPORTED)
set_target_properties(ffmpeg_swresample PROPERTIES IMPORTED_LOCATION "${FFMPEG_PREBUILT_DIR}/lib/libswresample.a")

add_library(ffmpeg_avutil STATIC IMPORTED)
set_target_properties(ffmpeg_avutil PROPERTIES IMPORTED_LOCATION "${FFMPEG_PREBUILT_DIR}/lib/libavutil.a")

add_library(
    haudio_engine
    SHARED
    decoder/FFmpegDecoder.cpp
    dsp/DspPipeline.cpp
    engine/OboeAudioEngine.cpp
    engine/UsbAudioOutput.cpp
    jni/audio_engine_jni.cpp
)

target_include_directories(
    haudio_engine
    PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    "${FFMPEG_PREBUILT_DIR}/include"
)

target_compile_features(haudio_engine PRIVATE cxx_std_20)

target_link_options(
    haudio_engine
    PRIVATE
    "-Wl,-Bsymbolic"
    "-Wl,--exclude-libs,ALL"
)

target_link_libraries(
    haudio_engine
    PRIVATE
    oboe::oboe
    ffmpeg_avformat
    ffmpeg_avcodec
    ffmpeg_swresample
    ffmpeg_avutil
    ${z-lib}
    ${m-lib}
    ${android-lib}
    ${log-lib}
)
