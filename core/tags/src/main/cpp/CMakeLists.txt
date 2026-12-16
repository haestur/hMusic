cmake_minimum_required(VERSION 3.22.1)

project(haudio_tags LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

find_library(log-lib log)

add_library(
    haudio_tags
    SHARED
    jni/taglib_jni.cpp
)

target_compile_features(haudio_tags PRIVATE cxx_std_20)

target_link_libraries(
    haudio_tags
    PRIVATE
    ${log-lib}
)
