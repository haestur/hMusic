package com.haudio.feature.settings.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.haudio.core.model.AccentPalette
import com.haudio.core.model.AudioOutputMode
import com.haudio.core.model.ReplayGainMode
import com.haudio.core.model.ShortTrackFilter
import com.haudio.core.model.ThemeMode
import com.haudio.core.model.UserPreferences
import com.haudio.core.model.VisualStyle
import com.haudio.core.source.api.UserPreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class DataStoreUserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : UserPreferencesRepository {

    override val preferences: Flow<UserPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            UserPreferences(
                visualStyle = prefs[KEY_VISUAL_STYLE].toEnumOrDefault(VisualStyle.MATERIAL_3),
                themeMode = prefs[KEY_THEME_MODE].toEnumOrDefault(ThemeMode.SYSTEM),
                amoledBlack = prefs[KEY_AMOLED_BLACK] ?: false,
                accentPalette = prefs[KEY_ACCENT_PALETTE].toEnumOrDefault(AccentPalette.DYNAMIC),
                playlistGridColumns = (prefs[KEY_PLAYLIST_GRID_COLUMNS] ?: UserPreferences.DEFAULT_PLAYLIST_COLUMNS)
                    .coerceIn(UserPreferences.MIN_PLAYLIST_COLUMNS, UserPreferences.MAX_PLAYLIST_COLUMNS),
                shortTrackFilter = prefs[KEY_SHORT_TRACK_FILTER].toEnumOrDefault(ShortTrackFilter.OFF),
                autoScanOnLaunch = prefs[KEY_AUTO_SCAN_ON_LAUNCH] ?: true,
                audioOutputMode = prefs[KEY_AUDIO_OUTPUT_MODE].toEnumOrDefault(AudioOutputMode.SYSTEM),
                pauseOnDisconnect = prefs[KEY_PAUSE_ON_DISCONNECT] ?: true,
                gaplessPlayback = prefs[KEY_GAPLESS_PLAYBACK] ?: true,
                replayGainMode = prefs[KEY_REPLAY_GAIN_MODE].toEnumOrDefault(ReplayGainMode.OFF),
                crossfadeMs = (prefs[KEY_CROSSFADE_MS] ?: 0).coerceIn(0, UserPreferences.MAX_CROSSFADE_MS),
                replayGainPreampDb = (prefs[KEY_REPLAY_GAIN_PREAMP_DB] ?: 0f).coerceIn(-15f, 15f),
            )
        }

    override suspend fun setVisualStyle(style: VisualStyle) {
        dataStore.edit { it[KEY_VISUAL_STYLE] = style.name }
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    override suspend fun setAmoledBlack(enabled: Boolean) {
        dataStore.edit { it[KEY_AMOLED_BLACK] = enabled }
    }

    override suspend fun setAccentPalette(palette: AccentPalette) {
        dataStore.edit { it[KEY_ACCENT_PALETTE] = palette.name }
    }

    override suspend fun setPlaylistGridColumns(columns: Int) {
        val clamped = columns.coerceIn(UserPreferences.MIN_PLAYLIST_COLUMNS, UserPreferences.MAX_PLAYLIST_COLUMNS)
        dataStore.edit { it[KEY_PLAYLIST_GRID_COLUMNS] = clamped }
    }

    override suspend fun setShortTrackFilter(filter: ShortTrackFilter) {
        dataStore.edit { it[KEY_SHORT_TRACK_FILTER] = filter.name }
    }

    override suspend fun setAutoScanOnLaunch(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_SCAN_ON_LAUNCH] = enabled }
    }

    override suspend fun setAudioOutputMode(mode: AudioOutputMode) {
        dataStore.edit { it[KEY_AUDIO_OUTPUT_MODE] = mode.name }
    }

    override suspend fun setPauseOnDisconnect(enabled: Boolean) {
        dataStore.edit { it[KEY_PAUSE_ON_DISCONNECT] = enabled }
    }

    override suspend fun setGaplessPlayback(enabled: Boolean) {
        dataStore.edit { it[KEY_GAPLESS_PLAYBACK] = enabled }
    }

    override suspend fun setReplayGainMode(mode: ReplayGainMode) {
        dataStore.edit { it[KEY_REPLAY_GAIN_MODE] = mode.name }
    }

    override suspend fun setCrossfadeMs(crossfadeMs: Int) {
        val clamped = crossfadeMs.coerceIn(0, UserPreferences.MAX_CROSSFADE_MS)
        dataStore.edit { it[KEY_CROSSFADE_MS] = clamped }
    }

    override suspend fun setReplayGainPreampDb(preampDb: Float) {
        val clamped = preampDb.coerceIn(-15f, 15f)
        dataStore.edit { it[KEY_REPLAY_GAIN_PREAMP_DB] = clamped }
    }

    private inline fun <reified T : Enum<T>> String?.toEnumOrDefault(defaultValue: T): T {
        if (this == null) return defaultValue
        return enumValues<T>().firstOrNull { it.name == this } ?: defaultValue
    }

    private companion object {
        val KEY_VISUAL_STYLE = stringPreferencesKey("visual_style")
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_AMOLED_BLACK = booleanPreferencesKey("amoled_black")
        val KEY_ACCENT_PALETTE = stringPreferencesKey("accent_palette")
        val KEY_PLAYLIST_GRID_COLUMNS = intPreferencesKey("playlist_grid_columns")
        val KEY_SHORT_TRACK_FILTER = stringPreferencesKey("short_track_filter")
        val KEY_AUTO_SCAN_ON_LAUNCH = booleanPreferencesKey("auto_scan_on_launch")
        val KEY_AUDIO_OUTPUT_MODE = stringPreferencesKey("audio_output_mode")
        val KEY_PAUSE_ON_DISCONNECT = booleanPreferencesKey("pause_on_disconnect")
        val KEY_GAPLESS_PLAYBACK = booleanPreferencesKey("gapless_playback")
        val KEY_REPLAY_GAIN_MODE = stringPreferencesKey("replay_gain_mode")
        val KEY_CROSSFADE_MS = intPreferencesKey("crossfade_ms")
        val KEY_REPLAY_GAIN_PREAMP_DB = floatPreferencesKey("replay_gain_preamp_db")
    }
}
