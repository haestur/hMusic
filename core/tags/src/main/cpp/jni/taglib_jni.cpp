#include <jni.h>
#include <string>

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_haudio_core_tags_NativeTagBridge_nativeGetBackendInfo(
    JNIEnv* env,
    jobject /* thiz */
) {
    const std::string info = "hAudio Tags JNI stub (TagLib pending)";
    return env->NewStringUTF(info.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_tags_NativeTagBridge_nativeHasTagSupport(
    JNIEnv* env,
    jobject /* thiz */,
    jstring filePath
) {
    if (filePath == nullptr) {
        return JNI_FALSE;
    }
    const char* rawPath = env->GetStringUTFChars(filePath, nullptr);
    const bool valid = rawPath != nullptr && rawPath[0] != '\0';
    if (rawPath != nullptr) {
        env->ReleaseStringUTFChars(filePath, rawPath);
    }
    return valid ? JNI_TRUE : JNI_FALSE;
}

} // extern "C"
