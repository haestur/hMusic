package com.haudio.core.model

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.Serializable

@Serializable
public enum class EqFilterType(public val nativeCode: Int) {
    PEAKING(0),
    LOW_SHELF(1),
    HIGH_SHELF(2),
    LOW_PASS(3),
    HIGH_PASS(4),
}

@Serializable
public data class PeqBand(
    public val frequencyHz: Float = 1000f,
    public val gainDb: Float = 0f,
    public val qFactor: Float = 1.41f,
    public val filterType: EqFilterType = EqFilterType.PEAKING,
    public val enabled: Boolean = true,
)

@Serializable
public data class DeviceEqProfile(
    public val deviceKey: String,
    public val deviceLabel: String,
    public val eqEnabled: Boolean,
    public val peqEnabled: Boolean,
    public val activePresetName: String,
    public val bandGainsDb: ImmutableList<Float>,
    public val peqBands: ImmutableList<PeqBand> = persistentListOf(),
)

@Serializable
public data class DspSettings(
    public val eqEnabled: Boolean = false,
    public val preampDb: Float = 0f,
    public val limiterEnabled: Boolean = true,
    public val balance: Float = 0f,
    public val bandGainsDb: ImmutableList<Float> = FLAT_BAND_GAINS,
    public val activePresetName: String = FLAT_PRESET_NAME,
    public val peqEnabled: Boolean = false,
    public val peqBands: ImmutableList<PeqBand> = persistentListOf(),
    public val crossfeedEnabled: Boolean = false,
    public val crossfeedLevel: Float = 0.5f,
    public val playbackSpeed: Float = 1.0f,
    public val pitchSemitones: Float = 0f,
    public val replayGainDb: Float = 0f,
    public val deviceProfiles: ImmutableList<DeviceEqProfile> = persistentListOf(),
) {
    public companion object {
        public const val BAND_COUNT: Int = 20
        public const val MAX_PEQ_BANDS: Int = 16
        public const val MIN_GAIN_DB: Float = -15f
        public const val MAX_GAIN_DB: Float = 15f
        public const val MIN_PEQ_FREQ_HZ: Float = 20f
        public const val MAX_PEQ_FREQ_HZ: Float = 20_000f
        public const val MIN_Q_FACTOR: Float = 0.1f
        public const val MAX_Q_FACTOR: Float = 18.0f
        public const val MIN_SPEED: Float = 0.5f
        public const val MAX_SPEED: Float = 2.0f
        public const val MIN_PITCH_SEMITONES: Float = -12f
        public const val MAX_PITCH_SEMITONES: Float = 12f
        public const val GAIN_STEP_DB: Float = 0.5f
        public const val FLAT_PRESET_NAME: String = "Flat"

        public val EQ_BAND_FREQUENCIES_HZ: ImmutableList<Int> = persistentListOf(
            31, 45, 62, 90, 125,
            180, 250, 355, 500, 710,
            1000, 1400, 2000, 2800, 4000,
            5600, 8000, 11200, 14000, 16000,
        )

        public val FLAT_BAND_GAINS: ImmutableList<Float> =
            List(BAND_COUNT) { 0f }.toImmutableList()

        public val BUILT_IN_PRESETS: ImmutableList<EqPreset> = persistentListOf(
            EqPreset(
                name = "Flat",
                gainsDb = FLAT_BAND_GAINS,
                isBuiltIn = true,
            ),
            EqPreset(
                name = "Bass Boost",
                gainsDb = persistentListOf(
                    6.5f, 6.0f, 5.5f, 4.5f, 3.0f,
                    1.5f, 0.5f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                ),
                isBuiltIn = true,
            ),
            EqPreset(
                name = "Vocal",
                gainsDb = persistentListOf(
                    -2.5f, -2.0f, -1.5f, -1.0f, 0f,
                    0.5f, 1.5f, 2.5f, 3.5f, 4.0f,
                    4.5f, 4.0f, 3.0f, 2.0f, 1.0f,
                    0f, -0.5f, -1.0f, -1.5f, -2.0f,
                ),
                isBuiltIn = true,
            ),
            EqPreset(
                name = "Rock",
                gainsDb = persistentListOf(
                    4.5f, 4.0f, 3.5f, 2.5f, 1.0f,
                    -0.5f, -1.5f, -1.5f, -1.0f, 0f,
                    1.0f, 2.0f, 3.0f, 3.5f, 4.0f,
                    4.5f, 4.0f, 3.5f, 3.0f, 2.5f,
                ),
                isBuiltIn = true,
            ),
            EqPreset(
                name = "Metal",
                gainsDb = persistentListOf(
                    5.5f, 5.0f, 4.0f, 2.5f, 0.5f,
                    -2.0f, -3.5f, -4.0f, -3.5f, -2.5f,
                    -1.0f, 1.5f, 3.5f, 4.5f, 5.0f,
                    5.5f, 5.0f, 4.0f, 3.0f, 2.5f,
                ),
                isBuiltIn = true,
            ),
            EqPreset(
                name = "Electronic",
                gainsDb = persistentListOf(
                    6.0f, 5.5f, 4.5f, 3.0f, 1.5f,
                    0f, -1.0f, -1.5f, -1.0f, 0f,
                    1.0f, 2.0f, 2.5f, 3.5f, 4.5f,
                    5.0f, 5.5f, 5.0f, 4.0f, 3.5f,
                ),
                isBuiltIn = true,
            ),
            EqPreset(
                name = "Acoustic",
                gainsDb = persistentListOf(
                    3.0f, 2.5f, 2.0f, 1.5f, 1.0f,
                    0.5f, 0.5f, 1.0f, 1.5f, 1.5f,
                    1.5f, 2.0f, 2.5f, 2.5f, 3.0f,
                    3.0f, 2.5f, 2.0f, 1.5f, 1.0f,
                ),
                isBuiltIn = true,
            ),
            EqPreset(
                name = "Classical",
                gainsDb = persistentListOf(
                    2.5f, 2.0f, 1.5f, 1.0f, 0.5f,
                    0f, 0f, 0f, 0f, 0f,
                    0.5f, 1.0f, 1.5f, 2.0f, 2.5f,
                    3.0f, 3.5f, 3.0f, 2.5f, 2.0f,
                ),
                isBuiltIn = true,
            ),
        )
    }
}

@Serializable
public data class EqPreset(
    public val name: String,
    public val gainsDb: ImmutableList<Float>,
    public val isBuiltIn: Boolean = false,
)
