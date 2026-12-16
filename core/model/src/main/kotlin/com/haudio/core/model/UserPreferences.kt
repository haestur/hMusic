package com.haudio.core.model

import kotlinx.serialization.Serializable

@Serializable
public enum class VisualStyle {
    MATERIAL_3,
    LIQUID_GLASS,
}

@Serializable
public enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

@Serializable
public enum class AccentPalette {
    DYNAMIC,
    COBALT,
    EMERALD,
    AMBER,
    CRIMSON,
    VIOLET,
    MONOCHROME,
}

@Serializable
public enum class ShortTrackFilter(public val minDurationMs: Long) {
    OFF(0L),
    UNDER_15_SEC(15_000L),
    UNDER_30_SEC(30_000L),
    UNDER_60_SEC(60_000L),
}

@Serializable
public enum class AudioOutputMode {
    SYSTEM,
    BIT_PERFECT,
    DIRECT_USB_DAC,
}

@Serializable
public enum class ReplayGainMode {
    OFF,
    TRACK,
    ALBUM,
    AUTO,
}

@Serializable
public data class UserPreferences(
    public val visualStyle: VisualStyle = VisualStyle.MATERIAL_3,
    public val themeMode: ThemeMode = ThemeMode.SYSTEM,
    public val amoledBlack: Boolean = false,
    public val accentPalette: AccentPalette = AccentPalette.DYNAMIC,
    public val playlistGridColumns: Int = DEFAULT_PLAYLIST_COLUMNS,
    public val shortTrackFilter: ShortTrackFilter = ShortTrackFilter.OFF,
    public val autoScanOnLaunch: Boolean = true,
    public val audioOutputMode: AudioOutputMode = AudioOutputMode.SYSTEM,
    public val pauseOnDisconnect: Boolean = true,
    public val gaplessPlayback: Boolean = true,
    public val replayGainMode: ReplayGainMode = ReplayGainMode.OFF,
    public val crossfadeMs: Int = 0,
    public val replayGainPreampDb: Float = 0f,
) {
    public companion object {
        public const val DEFAULT_PLAYLIST_COLUMNS: Int = 2
        public const val MIN_PLAYLIST_COLUMNS: Int = 2
        public const val MAX_PLAYLIST_COLUMNS: Int = 4
        public const val MAX_CROSSFADE_MS: Int = 12_000
    }
}
