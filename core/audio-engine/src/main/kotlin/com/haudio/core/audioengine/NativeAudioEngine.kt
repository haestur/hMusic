package com.haudio.core.audioengine

import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class NativeAudioEngine @Inject constructor() {

    public fun ensureLoaded() {
        if (loaded.compareAndSet(false, true)) {
            System.loadLibrary("haudio_engine")
        }
    }

    public fun create(): Long {
        ensureLoaded()
        return nativeCreate()
    }

    public external fun nativeCreate(): Long

    public external fun nativeDestroy(handle: Long)

    public external fun nativeGetOboeVersion(): String

    public external fun nativeOpenFd(
        handle: Long,
        fd: Int,
    ): Boolean

    public external fun nativePlay(handle: Long): Boolean

    public external fun nativePause(handle: Long)

    public external fun nativeSeekTo(
        handle: Long,
        positionMs: Long,
    ): Boolean

    public external fun nativeStop(handle: Long)

    public external fun nativeGetPositionMs(handle: Long): Long

    public external fun nativeGetDurationMs(handle: Long): Long

    public external fun nativeIsPlaying(handle: Long): Boolean

    public external fun nativeIsTrackEnded(handle: Long): Boolean

    public external fun nativeGetSignalDescription(handle: Long): String

    public external fun nativeUpdateDsp(
        handle: Long,
        eqEnabled: Boolean,
        preampDb: Double,
        limiterEnabled: Boolean,
        balance: Double,
        bandGainsDb: FloatArray,
    )

    private companion object {
        private val loaded = AtomicBoolean(false)
    }
}
