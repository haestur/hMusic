package com.haudio.core.source.api

import com.haudio.core.model.AccentPalette
import com.haudio.core.model.AudioOutputMode
import com.haudio.core.model.ReplayGainMode
import com.haudio.core.model.ShortTrackFilter
import com.haudio.core.model.ThemeMode
import com.haudio.core.model.UserPreferences
import com.haudio.core.model.VisualStyle
import kotlinx.coroutines.flow.Flow

public interface UserPreferencesRepository {
    public val preferences: Flow<UserPreferences>

    public suspend fun setVisualStyle(style: VisualStyle)

    public suspend fun setThemeMode(mode: ThemeMode)

    public suspend fun setAmoledBlack(enabled: Boolean)

    public suspend fun setAccentPalette(palette: AccentPalette)

    public suspend fun setPlaylistGridColumns(columns: Int)

    public suspend fun setShortTrackFilter(filter: ShortTrackFilter)

    public suspend fun setAutoScanOnLaunch(enabled: Boolean)

    public suspend fun setAudioOutputMode(mode: AudioOutputMode)

    public suspend fun setPauseOnDisconnect(enabled: Boolean)

    public suspend fun setGaplessPlayback(enabled: Boolean)

    public suspend fun setReplayGainMode(mode: ReplayGainMode)

    public suspend fun setCrossfadeMs(crossfadeMs: Int)

    public suspend fun setReplayGainPreampDb(preampDb: Float)
}
