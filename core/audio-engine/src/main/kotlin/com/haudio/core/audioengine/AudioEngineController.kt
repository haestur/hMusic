package com.haudio.core.audioengine

import com.haudio.core.model.DspSettings
import com.haudio.core.model.SignalPath
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class AudioEngineController @Inject constructor(
    private val nativeEngine: NativeAudioEngine,
) {
    private val engineHandle = AtomicLong(0L)
    private var latestDspSettings: DspSettings = DspSettings()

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

    public fun openFd(fd: Int): Boolean {
        val handle = getOrCreateHandle()
        return nativeEngine.nativeOpenFd(handle, fd)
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
        }
    }

    public fun currentSignalPath(): SignalPath {
        val handle = engineHandle.get()
        val outputDesc = if (handle != 0L) {
            nativeEngine.nativeGetSignalDescription(handle)
        } else {
            nativeEngine.ensureLoaded()
            "Oboe (${nativeEngine.nativeGetOboeVersion()})"
        }
        val stages = buildList {
            add("64-bit Float DSP")
            if (latestDspSettings.eqEnabled) {
                add("20-Band GEQ (${latestDspSettings.activePresetName})")
            }
            if (latestDspSettings.limiterEnabled) {
                add("Soft Limiter (-0.1 dBFS)")
            }
        }
        return SignalPath(
            sourceDescription = if (handle != 0L) "FFmpeg" else "Idle",
            dspStages = stages,
            outputDescription = outputDesc,
            isBitPerfect = false,
        )
    }
}
