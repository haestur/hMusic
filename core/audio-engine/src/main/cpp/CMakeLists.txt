cmake_minimum_required(VERSION 3.22.1)

project(haudio_engine LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

find_package(oboe REQUIRED CONFIG)
find_library(log-lib log)

add_library(
    haudio_engine
    SHARED
    engine/AudioEngine.cpp
    jni/audio_engine_jni.cpp
)

target_include_directories(
    haudio_engine
    PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/engine
)

target_compile_features(haudio_engine PRIVATE cxx_std_20)

target_link_libraries(
    haudio_engine
    PRIVATE
    oboe::oboe
    ${log-lib}
)
