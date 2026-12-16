cmake_minimum_required(VERSION 3.22.1)

project(haudio_tags LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

find_library(log-lib log)
find_library(z-lib z)

set(TAGLIB_PREBUILT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../third_party/prebuilt/${ANDROID_ABI}")
if(NOT EXISTS "${TAGLIB_PREBUILT_DIR}/lib/libtag.a")
    message(FATAL_ERROR "Prebuilt TagLib not found at ${TAGLIB_PREBUILT_DIR}. Run scripts/build_native_deps.sh first.")
endif()

add_library(taglib_static STATIC IMPORTED)
set_target_properties(taglib_static PROPERTIES IMPORTED_LOCATION "${TAGLIB_PREBUILT_DIR}/lib/libtag.a")

add_library(
    haudio_tags
    SHARED
    jni/taglib_jni.cpp
)

target_include_directories(
    haudio_tags
    PRIVATE
    "${TAGLIB_PREBUILT_DIR}/include"
    "${TAGLIB_PREBUILT_DIR}/include/taglib"
)

target_compile_features(haudio_tags PRIVATE cxx_std_20)

target_link_options(
    haudio_tags
    PRIVATE
    "-Wl,-Bsymbolic"
    "-Wl,--exclude-libs,ALL"
)

target_link_libraries(
    haudio_tags
    PRIVATE
    taglib_static
    ${z-lib}
    ${log-lib}
)
