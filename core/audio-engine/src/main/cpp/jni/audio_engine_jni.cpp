#include "decoder/FFmpegDecoder.h"
#include "engine/OboeAudioEngine.h"

#include <algorithm>
#include <array>
#include <jni.h>
#include <oboe/Version.h>
#include <sstream>
#include <vector>

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeCreate(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    auto* engine = new haudio::OboeAudioEngine();
    return reinterpret_cast<jlong>(engine);
}

JNIEXPORT void JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeDestroy(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    delete engine;
}

JNIEXPORT jstring JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeGetOboeVersion(
    JNIEnv* env,
    jobject /* thiz */
) {
    return env->NewStringUTF(oboe::getVersionText());
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeOpenFd(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle,
    jint fd
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    return (engine != nullptr && engine->openFd(static_cast<int>(fd))) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeOpenFdRange(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle,
    jint fd,
    jlong cueStartMs,
    jlong cueEndMs
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    return (engine != nullptr && engine->openFdWithRange(static_cast<int>(fd), cueStartMs, cueEndMs))
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeQueueNextFd(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle,
    jint fd,
    jlong cueStartMs,
    jlong cueEndMs
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    return (engine != nullptr && engine->queueNextFd(static_cast<int>(fd), cueStartMs, cueEndMs))
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeClearNextFd(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    if (engine != nullptr) {
        engine->clearNextFd();
    }
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativePlay(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    return (engine != nullptr && engine->play()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativePause(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    if (engine != nullptr) {
        engine->pause();
    }
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeSeekTo(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle,
    jlong positionMs
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    return (engine != nullptr && engine->seekTo(static_cast<int64_t>(positionMs))) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeStop(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    if (engine != nullptr) {
        engine->stop();
    }
}

JNIEXPORT jlong JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeGetPositionMs(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    return (engine != nullptr) ? static_cast<jlong>(engine->getPositionMs()) : 0L;
}

JNIEXPORT jlong JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeGetDurationMs(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    return (engine != nullptr) ? static_cast<jlong>(engine->getDurationMs()) : 0L;
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeIsPlaying(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    return (engine != nullptr && engine->isPlaying()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeIsTrackEnded(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    return (engine != nullptr && engine->isTrackEnded()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeConsumeGaplessTransition(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    return (engine != nullptr && engine->consumeGaplessTransition()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeSetOutputConfig(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle,
    jint mode,
    jint deviceId,
    jboolean exclusive
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    if (engine != nullptr) {
        engine->setOutputConfig(mode, deviceId, exclusive == JNI_TRUE);
    }
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeOpenUsbDac(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle,
    jint fd,
    jint interfaceNumber,
    jint alternateSetting,
    jint endpointAddress,
    jint maxPacketSize,
    jint bitDepth,
    jint sampleRateHz,
    jint clockSourceId,
    jint featureUnitId,
    jboolean isUac2
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    if (engine == nullptr) {
        return JNI_FALSE;
    }
    haudio::UsbDacEndpointConfig cfg{};
    cfg.fd = fd;
    cfg.interfaceNumber = interfaceNumber;
    cfg.alternateSetting = alternateSetting;
    cfg.endpointAddress = endpointAddress;
    cfg.maxPacketSize = maxPacketSize;
    cfg.bitDepth = bitDepth;
    cfg.sampleRateHz = sampleRateHz;
    cfg.clockSourceId = clockSourceId;
    cfg.featureUnitId = featureUnitId;
    cfg.isUac2 = (isUac2 == JNI_TRUE);
    return engine->openUsbDac(cfg) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeDisconnectUsbDac(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    if (engine != nullptr) {
        engine->disconnectUsbDac();
    }
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeSetUsbHardwareVolume(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle,
    jdouble normalizedVolume
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    return (engine != nullptr && engine->setUsbHardwareVolume(normalizedVolume)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeIsUsbDisconnected(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    return (engine != nullptr && engine->isUsbDisconnected()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeSetPlaybackOptions(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle,
    jboolean gaplessEnabled,
    jint crossfadeMs,
    jdouble speed,
    jdouble pitchSemitones
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    if (engine != nullptr) {
        engine->setGaplessEnabled(gaplessEnabled == JNI_TRUE);
        engine->setCrossfadeMs(crossfadeMs);
        engine->setSpeedPitch(speed, pitchSemitones);
    }
}

JNIEXPORT jstring JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeGetSignalDescription(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    if (engine == nullptr) {
        return env->NewStringUTF("Idle");
    }
    return env->NewStringUTF(engine->getSignalPathDescription().c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeIsUsingBitPerfect(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    return (engine != nullptr && engine->isUsingBitPerfectOutput()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeGetStreamMetadata(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    if (engine == nullptr) {
        return env->NewStringUTF("");
    }
    const haudio::DecodedStreamInfo info = engine->getStreamInfo();
    std::ostringstream out;
    out << info.codecName << '|'
        << info.sampleRateHz << '|'
        << info.bitDepth << '|'
        << info.channels << '|'
        << info.bitrateKbps << '|'
        << info.durationMs;
    return env->NewStringUTF(out.str().c_str());
}

JNIEXPORT void JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeUpdateDsp(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jboolean eqEnabled,
    jdouble preampDb,
    jboolean limiterEnabled,
    jdouble balance,
    jfloatArray bandGainsDb
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    if (engine == nullptr) {
        return;
    }

    std::array<double, haudio::DspPipeline::kEqBandCount> gains{};
    if (bandGainsDb != nullptr) {
        const jsize len = env->GetArrayLength(bandGainsDb);
        const jsize copyLen = std::min<jsize>(len, static_cast<jsize>(gains.size()));
        std::array<jfloat, haudio::DspPipeline::kEqBandCount> raw{};
        env->GetFloatArrayRegion(bandGainsDb, 0, copyLen, raw.data());
        for (jsize i = 0; i < copyLen; ++i) {
            gains[static_cast<std::size_t>(i)] = static_cast<double>(raw[static_cast<std::size_t>(i)]);
        }
    }

    engine->updateDsp(
        eqEnabled == JNI_TRUE,
        static_cast<double>(preampDb),
        limiterEnabled == JNI_TRUE,
        static_cast<double>(balance),
        gains.data(),
        gains.size()
    );
}

JNIEXPORT void JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeUpdateDspExtended(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jboolean peqEnabled,
    jfloatArray peqFreqsHz,
    jfloatArray peqGainsDb,
    jfloatArray peqQs,
    jintArray peqTypes,
    jbooleanArray peqBandEnabled,
    jboolean crossfeedEnabled,
    jdouble crossfeedLevel,
    jdouble replayGainDb
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    if (engine == nullptr) {
        return;
    }

    std::array<haudio::PeqBandConfig, haudio::DspPipeline::kPeqBandCount> bands{};
    std::size_t bandCount = 0;
    if (peqFreqsHz != nullptr && peqGainsDb != nullptr && peqQs != nullptr && peqTypes != nullptr && peqBandEnabled != nullptr) {
        const jsize rawLen = env->GetArrayLength(peqFreqsHz);
        bandCount = static_cast<std::size_t>(std::min<jsize>(rawLen, static_cast<jsize>(bands.size())));
        std::array<jfloat, haudio::DspPipeline::kPeqBandCount> freqs{};
        std::array<jfloat, haudio::DspPipeline::kPeqBandCount> gains{};
        std::array<jfloat, haudio::DspPipeline::kPeqBandCount> qs{};
        std::array<jint, haudio::DspPipeline::kPeqBandCount> types{};
        std::array<jboolean, haudio::DspPipeline::kPeqBandCount> enabled{};

        const auto jsLen = static_cast<jsize>(bandCount);
        env->GetFloatArrayRegion(peqFreqsHz, 0, jsLen, freqs.data());
        env->GetFloatArrayRegion(peqGainsDb, 0, jsLen, gains.data());
        env->GetFloatArrayRegion(peqQs, 0, jsLen, qs.data());
        env->GetIntArrayRegion(peqTypes, 0, jsLen, types.data());
        env->GetBooleanArrayRegion(peqBandEnabled, 0, jsLen, enabled.data());

        for (std::size_t i = 0; i < bandCount; ++i) {
            bands[i] = haudio::PeqBandConfig{
                .frequencyHz = static_cast<double>(freqs[i]),
                .gainDb = static_cast<double>(gains[i]),
                .qFactor = static_cast<double>(qs[i]),
                .filterType = static_cast<haudio::EqFilterType>(types[i]),
                .enabled = (enabled[i] == JNI_TRUE),
            };
        }
    }

    engine->updateDspExtended(
        peqEnabled == JNI_TRUE,
        bands.data(),
        bandCount,
        crossfeedEnabled == JNI_TRUE,
        static_cast<double>(crossfeedLevel),
        static_cast<double>(replayGainDb)
    );
}

JNIEXPORT jstring JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeProbeFd(
    JNIEnv* env,
    jobject /* thiz */,
    jint fd
) {
    haudio::FFmpegDecoder decoder;
    if (!decoder.openFd(static_cast<int>(fd))) {
        return env->NewStringUTF("");
    }
    const auto info = decoder.streamInfo();
    decoder.close();
    std::ostringstream oss;
    oss << info.codecName << "|"
        << info.sampleRateHz << "|"
        << info.bitDepth << "|"
        << info.channels << "|"
        << info.bitrateKbps << "|"
        << info.durationMs;
    return env->NewStringUTF(oss.str().c_str());
}

JNIEXPORT jfloatArray JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeDecodeAnalysisPcm(
    JNIEnv* env,
    jobject /* thiz */,
    jint fd,
    jlong offsetMs,
    jint maxFrames
) {
    haudio::FFmpegDecoder decoder;
    if (!decoder.openFd(static_cast<int>(fd)) || maxFrames <= 0) {
        return env->NewFloatArray(0);
    }
    if (offsetMs > 0) {
        decoder.seekToMs(offsetMs);
    }
    const auto info = decoder.streamInfo();
    std::vector<float> out;
    out.reserve(static_cast<std::size_t>(maxFrames) + 2);
    out.push_back(static_cast<float>(info.sampleRateHz));
    out.push_back(static_cast<float>(info.channels));

    std::vector<double> stereo;
    int32_t collected = 0;
    while (collected < maxFrames) {
        const auto status = decoder.decodeNext(stereo);
        if (status != haudio::DecodeStatus::OK || stereo.empty()) {
            break;
        }
        const std::size_t frames = stereo.size() / 2;
        for (std::size_t f = 0; f < frames && collected < maxFrames; ++f) {
            const float mono = static_cast<float>(0.5 * (stereo[f * 2] + stereo[f * 2 + 1]));
            out.push_back(mono);
            ++collected;
        }
    }
    decoder.close();

    jfloatArray result = env->NewFloatArray(static_cast<jsize>(out.size()));
    if (result != nullptr) {
        env->SetFloatArrayRegion(result, 0, static_cast<jsize>(out.size()), out.data());
    }
    return result;
}

} // extern "C"
