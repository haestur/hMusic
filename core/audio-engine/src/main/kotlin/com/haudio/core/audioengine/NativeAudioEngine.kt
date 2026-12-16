package com.haudio.core.audioengine

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class NativeAudioEngine @Inject constructor() {

    public external fun nativeCreate(): Long

    public external fun nativeDestroy(handle: Long)

    public external fun nativeGetOboeVersion(): String

    public external fun nativeStart(handle: Long): Boolean

    public external fun nativeStop(handle: Long)

    public companion object {
        init {
            System.loadLibrary("haudio_engine")
        }
    }
}
