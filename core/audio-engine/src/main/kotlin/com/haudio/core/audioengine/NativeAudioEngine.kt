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

    public external fun nativeOpenFdRange(
        handle: Long,
        fd: Int,
        cueStartMs: Long,
        cueEndMs: Long,
    ): Boolean

    public external fun nativeQueueNextFd(
        handle: Long,
        fd: Int,
        cueStartMs: Long,
        cueEndMs: Long,
    ): Boolean

    public external fun nativeClearNextFd(handle: Long)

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

    public external fun nativeConsumeGaplessTransition(handle: Long): Boolean

    public external fun nativeSetOutputConfig(
        handle: Long,
        mode: Int,
        deviceId: Int,
        exclusive: Boolean,
    )

    public external fun nativeOpenUsbDac(
        handle: Long,
        fd: Int,
        interfaceNumber: Int,
        alternateSetting: Int,
        endpointAddress: Int,
        maxPacketSize: Int,
        bitDepth: Int,
        sampleRateHz: Int,
        clockSourceId: Int,
        featureUnitId: Int,
        isUac2: Boolean,
    ): Boolean

    public external fun nativeDisconnectUsbDac(handle: Long)

    public external fun nativeSetUsbHardwareVolume(
        handle: Long,
        normalizedVolume: Double,
    ): Boolean

    public external fun nativeIsUsbDisconnected(handle: Long): Boolean

    public external fun nativeSetPlaybackOptions(
        handle: Long,
        gaplessEnabled: Boolean,
        crossfadeMs: Int,
        speed: Double,
        pitchSemitones: Double,
    )

    public external fun nativeGetSignalDescription(handle: Long): String

    public external fun nativeIsUsingBitPerfect(handle: Long): Boolean

    public external fun nativeGetStreamMetadata(handle: Long): String

    public external fun nativeUpdateDsp(
        handle: Long,
        eqEnabled: Boolean,
        preampDb: Double,
        limiterEnabled: Boolean,
        balance: Double,
        bandGainsDb: FloatArray,
    )

    public external fun nativeUpdateDspExtended(
        handle: Long,
        peqEnabled: Boolean,
        peqFreqsHz: FloatArray,
        peqGainsDb: FloatArray,
        peqQs: FloatArray,
        peqTypes: IntArray,
        peqBandEnabled: BooleanArray,
        crossfeedEnabled: Boolean,
        crossfeedLevel: Double,
        replayGainDb: Double,
    )

    public external fun nativeProbeFd(fd: Int): String

    public external fun nativeDecodeAnalysisPcm(
        fd: Int,
        offsetMs: Long,
        maxFrames: Int,
    ): FloatArray

    private companion object {
        private val loaded = AtomicBoolean(false)
    }
}
