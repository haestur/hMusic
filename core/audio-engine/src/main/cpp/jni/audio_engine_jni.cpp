#include "AudioEngine.h"

#include <jni.h>
#include <oboe/Version.h>

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeCreate(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    auto* engine = new haudio::AudioEngine();
    return reinterpret_cast<jlong>(engine);
}

JNIEXPORT void JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeDestroy(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::AudioEngine*>(handle);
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
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeStart(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::AudioEngine*>(handle);
    if (engine == nullptr) {
        return JNI_FALSE;
    }
    return engine->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_haudio_core_audioengine_NativeAudioEngine_nativeStop(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* engine = reinterpret_cast<haudio::AudioEngine*>(handle);
    if (engine != nullptr) {
        engine->stop();
    }
}

} // extern "C"
