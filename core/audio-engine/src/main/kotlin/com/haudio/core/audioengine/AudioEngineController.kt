package com.haudio.core.audioengine

import com.haudio.core.model.SignalPath
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class AudioEngineController @Inject constructor(
    private val nativeEngine: NativeAudioEngine,
) {
    public fun currentSignalPath(): SignalPath = SignalPath(
        sourceDescription = "Idle",
        dspStages = listOf("64-bit Float DSP (Bypass)"),
        outputDescription = "Oboe (${nativeEngine.nativeGetOboeVersion()})",
        isBitPerfect = false,
    )
}
