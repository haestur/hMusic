#include "engine/OboeAudioEngine.h"

#include <array>
#include <jni.h>
#include <oboe/Version.h>
#include <sstream>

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
    if (engine == nullptr) {
        return JNI_FALSE;
    }
    return engine->openFd(static_cast<int>(fd)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativePlay(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    if (engine == nullptr) {
        return JNI_FALSE;
    }
    return engine->play() ? JNI_TRUE : JNI_FALSE;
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
    if (engine == nullptr) {
        return JNI_FALSE;
    }
    return engine->seekTo(static_cast<int64_t>(positionMs)) ? JNI_TRUE : JNI_FALSE;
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
    if (engine == nullptr) {
        return JNI_FALSE;
    }
    return engine->isPlaying() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeIsTrackEnded(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::OboeAudioEngine*>(handle);
    if (engine == nullptr) {
        return JNI_FALSE;
    }
    return engine->isTrackEnded() ? JNI_TRUE : JNI_FALSE;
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
    const auto info = engine->getStreamInfo();
    const int32_t outRate = engine->getOutputSampleRateHz();
    std::ostringstream oss;
    if (info.sampleRateHz > 0) {
        oss << info.codecName << " " << info.bitDepth << "-bit/" << info.sampleRateHz << "Hz -> Oboe "
            << outRate << "Hz";
    } else {
        oss << "Oboe (" << oboe::getVersionText() << ")";
    }
    return env->NewStringUTF(oss.str().c_str());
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
        const jsize copyLen = (len < static_cast<jsize>(gains.size()))
            ? len
            : static_cast<jsize>(gains.size());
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

} // extern "C"
