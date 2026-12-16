#!/usr/bin/env bash
set -euo pipefail

FFMPEG_VERSION="7.1"
FFMPEG_URL="https://ffmpeg.org/releases/ffmpeg-${FFMPEG_VERSION}.tar.xz"
API_LEVEL="26"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
THIRD_PARTY_DIR="${ROOT_DIR}/core/audio-engine/third_party"
BUILD_ROOT="${THIRD_PARTY_DIR}/build"
PREBUILT_ROOT="${THIRD_PARTY_DIR}/prebuilt"

NDK_DIR="${ANDROID_NDK_HOME:-${ANDROID_HOME:-}/ndk/27.1.12297006}"
if [ ! -d "${NDK_DIR}" ]; then
  echo "ERROR: Android NDK 27.1.12297006 not found at '${NDK_DIR}'." >&2
  exit 1
fi

HOST_OS="$(uname -s | tr '[:upper:]' '[:lower:]')"
case "${HOST_OS}" in
  linux*) HOST_TAG="linux-x86_64" ;;
  darwin*) HOST_TAG="darwin-x86_64" ;;
  *) echo "Unsupported host OS: ${HOST_OS}" >&2; exit 1 ;;
esac

TOOLCHAIN="${NDK_DIR}/toolchains/llvm/prebuilt/${HOST_TAG}"
if [ ! -d "${TOOLCHAIN}" ]; then
  echo "ERROR: NDK LLVM toolchain not found at '${TOOLCHAIN}'." >&2
  exit 1
fi

mkdir -p "${BUILD_ROOT}" "${PREBUILT_ROOT}"

ARCHIVE_PATH="${BUILD_ROOT}/ffmpeg-${FFMPEG_VERSION}.tar.xz"
SRC_DIR="${BUILD_ROOT}/ffmpeg-${FFMPEG_VERSION}"

if [ ! -f "${ARCHIVE_PATH}" ]; then
  echo "Downloading FFmpeg ${FFMPEG_VERSION}..."
  curl -fSL --retry 3 "${FFMPEG_URL}" -o "${ARCHIVE_PATH}"
fi

if [ ! -d "${SRC_DIR}" ]; then
  echo "Extracting FFmpeg ${FFMPEG_VERSION}..."
  tar -xf "${ARCHIVE_PATH}" -C "${BUILD_ROOT}"
fi

build_abi() {
  local ABI="$1"
  local TARGET_TRIPLE="$2"
  local ARCH="$3"
  local CPU="$4"
  local EXTRA_CFLAGS="$5"
  local ASM_OPT="$6"

  local PREFIX="${PREBUILT_ROOT}/${ABI}"
  local ABI_BUILD_DIR="${BUILD_ROOT}/out-${ABI}"

  if [ -f "${PREFIX}/lib/libavformat.a" ] &&
     [ -f "${PREFIX}/lib/libavcodec.a" ] &&
     [ -f "${PREFIX}/lib/libswresample.a" ] &&
     [ -f "${PREFIX}/lib/libavutil.a" ]; then
    echo "Prebuilt FFmpeg already exists for ${ABI}, skipping."
    return 0
  fi

  rm -rf "${ABI_BUILD_DIR}" "${PREFIX}"
  mkdir -p "${ABI_BUILD_DIR}" "${PREFIX}"

  local CC="${TOOLCHAIN}/bin/${TARGET_TRIPLE}${API_LEVEL}-clang"
  local CXX="${TOOLCHAIN}/bin/${TARGET_TRIPLE}${API_LEVEL}-clang++"
  local AR="${TOOLCHAIN}/bin/llvm-ar"
  local NM="${TOOLCHAIN}/bin/llvm-nm"
  local RANLIB="${TOOLCHAIN}/bin/llvm-ranlib"
  local STRIP="${TOOLCHAIN}/bin/llvm-strip"

  echo "Configuring FFmpeg ${FFMPEG_VERSION} for ${ABI}..."
  pushd "${ABI_BUILD_DIR}" >/dev/null

  local CONFIGURE_ARGS=(
    "--prefix=${PREFIX}"
    "--target-os=android"
    "--arch=${ARCH}"
    "--cpu=${CPU}"
    "--enable-cross-compile"
    "--cc=${CC}"
    "--cxx=${CXX}"
    "--ar=${AR}"
    "--nm=${NM}"
    "--ranlib=${RANLIB}"
    "--strip=${STRIP}"
    "--sysroot=${TOOLCHAIN}/sysroot"
    "--extra-cflags=${EXTRA_CFLAGS}"
    "--enable-static"
    "--disable-shared"
    "--enable-pic"
    "--disable-debug"
    "--disable-symver"
    "--disable-programs"
    "--disable-doc"
    "--disable-everything"
    "--disable-network"
    "--disable-avdevice"
    "--disable-avfilter"
    "--disable-swscale"
    "--disable-postproc"
    "--disable-vulkan"
    "--enable-avformat"
    "--enable-avcodec"
    "--enable-swresample"
    "--enable-avutil"
    "--enable-demuxer=flac,wav,aiff,ape,wv,dsf,iff,mp3,aac,ogg,mov,matroska,asf,pcm_*"
    "--enable-decoder=flac,alac,ape,wavpack,dsd_lsbf,dsd_msbf,dsd_lsbf_planar,dsd_msbf_planar,mp3,mp3float,aac,aac_latm,opus,vorbis,wmav1,wmav2,wmapro,wmalossless,pcm_*"
    "--enable-parser=flac,mpegaudio,aac,aac_latm,opus,vorbis"
    "--enable-protocol=file"
  )

  if [ -n "${ASM_OPT}" ]; then
    CONFIGURE_ARGS+=("${ASM_OPT}")
  fi

  "${SRC_DIR}/configure" "${CONFIGURE_ARGS[@]}"

  make -j"$(nproc)"
  make install

  # Remove pkgconfig/share clutter, keeping only static archives and headers
  rm -rf "${PREFIX}/lib/pkgconfig" "${PREFIX}/share"
  popd >/dev/null
}

build_abi "arm64-v8a" "aarch64-linux-android" "aarch64" "armv8-a" "-O2 -fPIC" ""
build_abi "armeabi-v7a" "armv7a-linux-androideabi" "arm" "armv7-a" "-O2 -fPIC -march=armv7-a -mfloat-abi=softfp" "--disable-asm"

echo "Cleaning temporary FFmpeg build files..."
rm -rf "${BUILD_ROOT}"

echo "FFmpeg ${FFMPEG_VERSION} prebuilt libraries ready in ${PREBUILT_ROOT}"
