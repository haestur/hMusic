package com.haudio.core.audioengine

import com.haudio.core.model.AudioFormatFormatter
import com.haudio.core.model.DspSettings
import com.haudio.core.model.SignalPath
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

public data class ProbedStreamMetadata(
    public val codecName: String,
    public val sampleRateHz: Int,
    public val bitDepth: Int,
    public val channels: Int,
    public val bitrateKbps: Int,
    public val durationMs: Long,
)

public data class DecodedAnalysisChunk(
    public val sampleRateHz: Int,
    public val channels: Int,
    public val monoSamples: FloatArray,
)

@Singleton
public class AudioEngineController @Inject constructor(
    private val nativeEngine: NativeAudioEngine,
) {
    private val engineHandle = AtomicLong(0L)
    private var latestDspSettings: DspSettings = DspSettings()
    private var latestReplayGainDb: Float = 0f
    private var latestBitPerfectStatus: String = "System (Oboe Shared)"

    public fun getOrCreateHandle(): Long {
        val existing = engineHandle.get()
        if (existing != 0L) return existing
        val created = nativeEngine.create()
        return if (engineHandle.compareAndSet(0L, created)) {
            applyDspSettings(latestDspSettings)
            created
        } else {
            nativeEngine.nativeDestroy(created)
            engineHandle.get()
        }
    }

    public fun openFd(
        fd: Int,
        cueStartMs: Long = 0L,
        cueEndMs: Long = 0L,
    ): Boolean {
        val handle = getOrCreateHandle()
        return if (cueStartMs > 0L || cueEndMs > 0L) {
            nativeEngine.nativeOpenFdRange(handle, fd, cueStartMs, cueEndMs)
        } else {
            nativeEngine.nativeOpenFd(handle, fd)
        }
    }

    public fun queueNextFd(
        fd: Int,
        cueStartMs: Long = 0L,
        cueEndMs: Long = 0L,
    ): Boolean {
        val handle = engineHandle.get()
        return handle != 0L && nativeEngine.nativeQueueNextFd(handle, fd, cueStartMs, cueEndMs)
    }

    public fun clearNextFd() {
        val handle = engineHandle.get()
        if (handle != 0L) {
            nativeEngine.nativeClearNextFd(handle)
        }
    }

    public fun play(): Boolean {
        val handle = engineHandle.get()
        return handle != 0L && nativeEngine.nativePlay(handle)
    }

    public fun pause() {
        val handle = engineHandle.get()
        if (handle != 0L) {
            nativeEngine.nativePause(handle)
        }
    }

    public fun seekTo(positionMs: Long): Boolean {
        val handle = engineHandle.get()
        return handle != 0L && nativeEngine.nativeSeekTo(handle, positionMs)
    }

    public fun stop() {
        val handle = engineHandle.get()
        if (handle != 0L) {
            nativeEngine.nativeStop(handle)
        }
    }

    public fun release() {
        val handle = engineHandle.getAndSet(0L)
        if (handle != 0L) {
            nativeEngine.nativeDestroy(handle)
        }
    }

    public fun getPositionMs(): Long {
        val handle = engineHandle.get()
        return if (handle != 0L) nativeEngine.nativeGetPositionMs(handle) else 0L
    }

    public fun getDurationMs(): Long {
        val handle = engineHandle.get()
        return if (handle != 0L) nativeEngine.nativeGetDurationMs(handle) else 0L
    }

    public fun isPlaying(): Boolean {
        val handle = engineHandle.get()
        return handle != 0L && nativeEngine.nativeIsPlaying(handle)
    }

    public fun isTrackEnded(): Boolean {
        val handle = engineHandle.get()
        return handle != 0L && nativeEngine.nativeIsTrackEnded(handle)
    }

    public fun consumeGaplessTransition(): Boolean {
        val handle = engineHandle.get()
        return handle != 0L && nativeEngine.nativeConsumeGaplessTransition(handle)
    }

    public fun isUsbDisconnected(): Boolean {
        val handle = engineHandle.get()
        return handle != 0L && nativeEngine.nativeIsUsbDisconnected(handle)
    }

    public fun configureOutput(
        modeCode: Int,
        deviceId: Int,
        exclusive: Boolean,
        statusLabel: String,
    ) {
        latestBitPerfectStatus = statusLabel
        val handle = getOrCreateHandle()
        nativeEngine.nativeSetOutputConfig(handle, modeCode, deviceId, exclusive)
    }

    public fun openUsbDac(
        fd: Int,
        descriptor: UsbAudioEndpointDescriptor,
        sampleRateHz: Int,
    ): Boolean {
        val handle = getOrCreateHandle()
        return nativeEngine.nativeOpenUsbDac(
            handle = handle,
            fd = fd,
            interfaceNumber = descriptor.interfaceNumber,
            alternateSetting = descriptor.alternateSetting,
            endpointAddress = descriptor.endpointAddress,
            maxPacketSize = descriptor.maxPacketSize,
            bitDepth = descriptor.bitDepth,
            sampleRateHz = sampleRateHz.coerceAtLeast(descriptor.sampleRates.firstOrNull() ?: 48000),
            clockSourceId = descriptor.clockSourceId,
            featureUnitId = descriptor.featureUnitId,
            isUac2 = descriptor.isUac2,
        )
    }

    public fun disconnectUsbDac() {
        val handle = engineHandle.get()
        if (handle != 0L) {
            nativeEngine.nativeDisconnectUsbDac(handle)
        }
    }

    public fun setUsbHardwareVolume(normalizedVolume: Double): Boolean {
        val handle = engineHandle.get()
        return handle != 0L && nativeEngine.nativeSetUsbHardwareVolume(handle, normalizedVolume)
    }

    public fun setPlaybackOptions(
        gaplessEnabled: Boolean,
        crossfadeMs: Int,
        speed: Float = latestDspSettings.playbackSpeed,
        pitchSemitones: Float = latestDspSettings.pitchSemitones,
    ) {
        val handle = engineHandle.get()
        if (handle != 0L) {
            nativeEngine.nativeSetPlaybackOptions(
                handle = handle,
                gaplessEnabled = gaplessEnabled,
                crossfadeMs = crossfadeMs,
                speed = speed.toDouble(),
                pitchSemitones = pitchSemitones.toDouble(),
            )
        }
    }

    public fun setTrackReplayGainDb(replayGainDb: Float) {
        latestReplayGainDb = replayGainDb
        applyDspSettings(latestDspSettings)
    }

    public fun applyDspSettings(settings: DspSettings) {
        latestDspSettings = settings
        val handle = engineHandle.get()
        if (handle != 0L) {
            nativeEngine.nativeUpdateDsp(
                handle = handle,
                eqEnabled = settings.eqEnabled,
                preampDb = settings.preampDb.toDouble(),
                limiterEnabled = settings.limiterEnabled,
                balance = settings.balance.toDouble(),
                bandGainsDb = settings.bandGainsDb.toFloatArray(),
            )

            val peq = settings.peqBands.take(DspSettings.MAX_PEQ_BANDS)
            nativeEngine.nativeUpdateDspExtended(
                handle = handle,
                peqEnabled = settings.peqEnabled,
                peqFreqsHz = peq.map { it.frequencyHz }.toFloatArray(),
                peqGainsDb = peq.map { it.gainDb }.toFloatArray(),
                peqQs = peq.map { it.qFactor }.toFloatArray(),
                peqTypes = peq.map { it.filterType.nativeCode }.toIntArray(),
                peqBandEnabled = peq.map { it.enabled }.toBooleanArray(),
                crossfeedEnabled = settings.crossfeedEnabled,
                crossfeedLevel = settings.crossfeedLevel.toDouble(),
                replayGainDb = (settings.replayGainDb + latestReplayGainDb).toDouble(),
            )

            nativeEngine.nativeSetPlaybackOptions(
                handle = handle,
                gaplessEnabled = true,
                crossfadeMs = 0,
                speed = settings.playbackSpeed.toDouble(),
                pitchSemitones = settings.pitchSemitones.toDouble(),
            )
        }
    }

    public fun probeFd(fd: Int): ProbedStreamMetadata? {
        return runCatching {
            nativeEngine.ensureLoaded()
            parseStreamMetadata(nativeEngine.nativeProbeFd(fd))
        }.getOrNull()
    }

    public fun getOpenStreamMetadata(): ProbedStreamMetadata? {
        val handle = engineHandle.get()
        if (handle == 0L) return null
        return runCatching {
            parseStreamMetadata(nativeEngine.nativeGetStreamMetadata(handle))
        }.getOrNull()
    }

    private fun parseStreamMetadata(raw: String): ProbedStreamMetadata? {
        if (raw.isBlank()) return null
        val parts = raw.split('|')
        if (parts.size < 6) return null
        return ProbedStreamMetadata(
            codecName = parts[0],
            sampleRateHz = parts[1].toIntOrNull() ?: 0,
            bitDepth = parts[2].toIntOrNull() ?: 0,
            channels = parts[3].toIntOrNull() ?: 0,
            bitrateKbps = parts[4].toIntOrNull() ?: 0,
            durationMs = parts[5].toLongOrNull() ?: 0L,
        )
    }

    public fun decodeAnalysisPcm(
        fd: Int,
        offsetMs: Long = 0L,
        maxFrames: Int = 65_536,
    ): DecodedAnalysisChunk? {
        return runCatching {
            nativeEngine.ensureLoaded()
            val raw = nativeEngine.nativeDecodeAnalysisPcm(fd, offsetMs, maxFrames)
            if (raw.size <= 2) return@runCatching null
            DecodedAnalysisChunk(
                sampleRateHz = raw[0].toInt().coerceAtLeast(8_000),
                channels = raw[1].toInt().coerceAtLeast(1),
                monoSamples = raw.copyOfRange(2, raw.size),
            )
        }.getOrNull()
    }

    public fun currentSignalPath(): SignalPath {
        val handle = engineHandle.get()
        val isBitPerfect = if (handle != 0L) nativeEngine.nativeIsUsingBitPerfect(handle) else false
        val outputDesc = if (handle != 0L) {
            nativeEngine.nativeGetSignalDescription(handle)
        } else {
            runCatching {
                nativeEngine.ensureLoaded()
                "Oboe (${nativeEngine.nativeGetOboeVersion()}) • $latestBitPerfectStatus"
            }.getOrDefault(latestBitPerfectStatus)
        }
        val stages = buildList {
            add("64-bit Float IEEE 754")
            if (latestDspSettings.eqEnabled) {
                add("20-Band GEQ (${latestDspSettings.activePresetName})")
            }
            if (latestDspSettings.peqEnabled && latestDspSettings.peqBands.any { it.enabled }) {
                add("PEQ (${latestDspSettings.peqBands.count { it.enabled }} полос)")
            }
            if (latestDspSettings.crossfeedEnabled) {
                add("Bauer Crossfeed")
            }
            if (kotlin.math.abs(latestReplayGainDb) > 0.05f) {
                add(String.format(java.util.Locale.US, "ReplayGain %+.1f dB", latestReplayGainDb))
            }
            if (latestDspSettings.limiterEnabled) {
                add("Soft Limiter (-0.1 dBFS)")
            }
            if (isBitPerfect) {
                add(latestBitPerfectStatus)
            }
        }
        val outRateFormatted = outputDesc.substringAfter("Oboe Audio ")
            .substringBefore("Hz")
            .toIntOrNull()
            ?.let { AudioFormatFormatter.formatSampleRate(it) }
        val normalizedOutput = if (outRateFormatted != null) {
            outputDesc.replace(Regex("""\d+Hz$"""), outRateFormatted)
        } else {
            outputDesc
        }
        return SignalPath(
            sourceDescription = if (handle != 0L) "FFmpeg Decoder" else "Idle",
            dspStages = stages,
            outputDescription = normalizedOutput,
            isBitPerfect = isBitPerfect,
        )
    }
}
