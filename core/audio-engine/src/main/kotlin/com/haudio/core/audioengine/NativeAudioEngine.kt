package com.haudio.core.audioengine

import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

public interface NativeAudioGateway {
    public fun ensureLoaded()
    public fun create(): Long
    public fun destroy(handle: Long)
    public fun getOboeVersion(): String
    public fun openFd(handle: Long, fd: Int): Boolean
    public fun openFdRange(handle: Long, fd: Int, cueStartMs: Long, cueEndMs: Long): Boolean
    public fun queueNextFd(handle: Long, fd: Int, cueStartMs: Long, cueEndMs: Long): Boolean
    public fun clearNextFd(handle: Long)
    public fun play(handle: Long): Boolean
    public fun pause(handle: Long)
    public fun seekTo(handle: Long, positionMs: Long): Boolean
    public fun stop(handle: Long)
    public fun getPositionMs(handle: Long): Long
    public fun getDurationMs(handle: Long): Long
    public fun isPlaying(handle: Long): Boolean
    public fun isTrackEnded(handle: Long): Boolean
    public fun consumeGaplessTransition(handle: Long): Boolean
    public fun setOutputConfig(handle: Long, mode: Int, deviceId: Int, exclusive: Boolean)
    public fun openUsbDac(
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

    public fun disconnectUsbDac(handle: Long)
    public fun setUsbHardwareVolume(handle: Long, normalizedVolume: Double): Boolean
    public fun isUsbDisconnected(handle: Long): Boolean
    public fun setPlaybackOptions(
        handle: Long,
        gaplessEnabled: Boolean,
        crossfadeMs: Int,
        speed: Double,
        pitchSemitones: Double,
    )

    public fun getSignalDescription(handle: Long): String
    public fun isUsingBitPerfect(handle: Long): Boolean
    public fun getStreamMetadata(handle: Long): String
    public fun updateDsp(
        handle: Long,
        eqEnabled: Boolean,
        preampDb: Double,
        limiterEnabled: Boolean,
        balance: Double,
        bandGainsDb: FloatArray,
    )

    public fun updateDspExtended(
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

    public fun probeFd(fd: Int): String
    public fun decodeAnalysisPcm(fd: Int, offsetMs: Long, maxFrames: Int): FloatArray
}

@Singleton
public class NativeAudioEngine @Inject constructor() : NativeAudioGateway {

    override fun ensureLoaded() {
        if (loaded.compareAndSet(false, true)) {
            System.loadLibrary("haudio_engine")
        }
    }

    override fun create(): Long {
        ensureLoaded()
        return nativeCreate()
    }

    override fun destroy(handle: Long): Unit = nativeDestroy(handle)
    override fun getOboeVersion(): String = nativeGetOboeVersion()
    override fun openFd(handle: Long, fd: Int): Boolean = nativeOpenFd(handle, fd)
    override fun openFdRange(handle: Long, fd: Int, cueStartMs: Long, cueEndMs: Long): Boolean =
        nativeOpenFdRange(handle, fd, cueStartMs, cueEndMs)

    override fun queueNextFd(handle: Long, fd: Int, cueStartMs: Long, cueEndMs: Long): Boolean =
        nativeQueueNextFd(handle, fd, cueStartMs, cueEndMs)

    override fun clearNextFd(handle: Long): Unit = nativeClearNextFd(handle)
    override fun play(handle: Long): Boolean = nativePlay(handle)
    override fun pause(handle: Long): Unit = nativePause(handle)
    override fun seekTo(handle: Long, positionMs: Long): Boolean = nativeSeekTo(handle, positionMs)
    override fun stop(handle: Long): Unit = nativeStop(handle)
    override fun getPositionMs(handle: Long): Long = nativeGetPositionMs(handle)
    override fun getDurationMs(handle: Long): Long = nativeGetDurationMs(handle)
    override fun isPlaying(handle: Long): Boolean = nativeIsPlaying(handle)
    override fun isTrackEnded(handle: Long): Boolean = nativeIsTrackEnded(handle)
    override fun consumeGaplessTransition(handle: Long): Boolean = nativeConsumeGaplessTransition(handle)
    override fun setOutputConfig(handle: Long, mode: Int, deviceId: Int, exclusive: Boolean): Unit =
        nativeSetOutputConfig(handle, mode, deviceId, exclusive)

    override fun openUsbDac(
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
    ): Boolean = nativeOpenUsbDac(
        handle = handle,
        fd = fd,
        interfaceNumber = interfaceNumber,
        alternateSetting = alternateSetting,
        endpointAddress = endpointAddress,
        maxPacketSize = maxPacketSize,
        bitDepth = bitDepth,
        sampleRateHz = sampleRateHz,
        clockSourceId = clockSourceId,
        featureUnitId = featureUnitId,
        isUac2 = isUac2,
    )

    override fun disconnectUsbDac(handle: Long): Unit = nativeDisconnectUsbDac(handle)
    override fun setUsbHardwareVolume(handle: Long, normalizedVolume: Double): Boolean =
        nativeSetUsbHardwareVolume(handle, normalizedVolume)

    override fun isUsbDisconnected(handle: Long): Boolean = nativeIsUsbDisconnected(handle)
    override fun setPlaybackOptions(
        handle: Long,
        gaplessEnabled: Boolean,
        crossfadeMs: Int,
        speed: Double,
        pitchSemitones: Double,
    ): Unit = nativeSetPlaybackOptions(handle, gaplessEnabled, crossfadeMs, speed, pitchSemitones)

    override fun getSignalDescription(handle: Long): String = nativeGetSignalDescription(handle)
    override fun isUsingBitPerfect(handle: Long): Boolean = nativeIsUsingBitPerfect(handle)
    override fun getStreamMetadata(handle: Long): String = nativeGetStreamMetadata(handle)
    override fun updateDsp(
        handle: Long,
        eqEnabled: Boolean,
        preampDb: Double,
        limiterEnabled: Boolean,
        balance: Double,
        bandGainsDb: FloatArray,
    ): Unit = nativeUpdateDsp(handle, eqEnabled, preampDb, limiterEnabled, balance, bandGainsDb)

    override fun updateDspExtended(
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
    ): Unit = nativeUpdateDspExtended(
        handle = handle,
        peqEnabled = peqEnabled,
        peqFreqsHz = peqFreqsHz,
        peqGainsDb = peqGainsDb,
        peqQs = peqQs,
        peqTypes = peqTypes,
        peqBandEnabled = peqBandEnabled,
        crossfeedEnabled = crossfeedEnabled,
        crossfeedLevel = crossfeedLevel,
        replayGainDb = replayGainDb,
    )

    override fun probeFd(fd: Int): String = nativeProbeFd(fd)
    override fun decodeAnalysisPcm(fd: Int, offsetMs: Long, maxFrames: Int): FloatArray =
        nativeDecodeAnalysisPcm(fd, offsetMs, maxFrames)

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
