package com.haudio.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.haudio.core.model.AccentPalette
import com.haudio.core.model.AudioOutputMode
import com.haudio.core.model.ReplayGainMode
import com.haudio.core.model.ShortTrackFilter
import com.haudio.core.model.ThemeMode
import com.haudio.core.model.UserPreferences
import com.haudio.core.model.VisualStyle
import com.haudio.core.source.api.UserPreferencesRepository
import com.haudio.feature.settings.di.SettingsIoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
public data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val isLoaded: Boolean = false,
)

public sealed interface SettingsUiIntent {
    public data class SetVisualStyle(public val style: VisualStyle) : SettingsUiIntent
    public data class SetThemeMode(public val mode: ThemeMode) : SettingsUiIntent
    public data class SetAmoledBlack(public val enabled: Boolean) : SettingsUiIntent
    public data class SetAccentPalette(public val palette: AccentPalette) : SettingsUiIntent
    public data class SetPlaylistGridColumns(public val columns: Int) : SettingsUiIntent
    public data class SetShortTrackFilter(public val filter: ShortTrackFilter) : SettingsUiIntent
    public data class SetAutoScanOnLaunch(public val enabled: Boolean) : SettingsUiIntent
    public data class SetAudioOutputMode(public val mode: AudioOutputMode) : SettingsUiIntent
    public data class SetPauseOnDisconnect(public val enabled: Boolean) : SettingsUiIntent
    public data class SetGaplessPlayback(public val enabled: Boolean) : SettingsUiIntent
    public data class SetReplayGainMode(public val mode: ReplayGainMode) : SettingsUiIntent
    public data class SetCrossfadeMs(public val crossfadeMs: Int) : SettingsUiIntent
    public data class SetReplayGainPreampDb(public val preampDb: Float) : SettingsUiIntent
}

@HiltViewModel
public class SettingsViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository,
    @SettingsIoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    public val uiState: StateFlow<SettingsUiState> = preferencesRepository.preferences
        .map { prefs ->
            SettingsUiState(
                preferences = prefs,
                isLoaded = true,
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SettingsUiState(),
        )

    public fun onIntent(intent: SettingsUiIntent) {
        viewModelScope.launch(ioDispatcher) {
            when (intent) {
                is SettingsUiIntent.SetVisualStyle -> preferencesRepository.setVisualStyle(intent.style)
                is SettingsUiIntent.SetThemeMode -> preferencesRepository.setThemeMode(intent.mode)
                is SettingsUiIntent.SetAmoledBlack -> preferencesRepository.setAmoledBlack(intent.enabled)
                is SettingsUiIntent.SetAccentPalette -> preferencesRepository.setAccentPalette(intent.palette)
                is SettingsUiIntent.SetPlaylistGridColumns -> preferencesRepository.setPlaylistGridColumns(intent.columns)
                is SettingsUiIntent.SetShortTrackFilter -> preferencesRepository.setShortTrackFilter(intent.filter)
                is SettingsUiIntent.SetAutoScanOnLaunch -> preferencesRepository.setAutoScanOnLaunch(intent.enabled)
                is SettingsUiIntent.SetAudioOutputMode -> preferencesRepository.setAudioOutputMode(intent.mode)
                is SettingsUiIntent.SetPauseOnDisconnect -> preferencesRepository.setPauseOnDisconnect(intent.enabled)
                is SettingsUiIntent.SetGaplessPlayback -> preferencesRepository.setGaplessPlayback(intent.enabled)
                is SettingsUiIntent.SetReplayGainMode -> preferencesRepository.setReplayGainMode(intent.mode)
                is SettingsUiIntent.SetCrossfadeMs -> preferencesRepository.setCrossfadeMs(intent.crossfadeMs)
                is SettingsUiIntent.SetReplayGainPreampDb -> preferencesRepository.setReplayGainPreampDb(intent.preampDb)
            }
        }
    }
}
