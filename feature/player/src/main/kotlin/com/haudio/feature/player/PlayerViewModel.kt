package com.haudio.feature.player

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.haudio.core.audioengine.AudioEngineController
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.model.PlaybackState
import com.haudio.core.model.SignalPath
import com.haudio.core.model.SleepTimerState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@Immutable
public data class PlayerUiState(
    val playbackState: PlaybackState = PlaybackState(),
    val signalPath: SignalPath? = null,
    val sleepTimerState: SleepTimerState = SleepTimerState(),
    val showQueueSheet: Boolean = false,
)

public sealed interface PlayerUiIntent {
    public data object TogglePlayPause : PlayerUiIntent
    public data class SeekTo(public val positionMs: Long) : PlayerUiIntent
    public data object SkipNext : PlayerUiIntent
    public data object SkipPrevious : PlayerUiIntent
    public data object ToggleShuffle : PlayerUiIntent
    public data object CycleRepeatMode : PlayerUiIntent
    public data class PlayFromQueueIndex(public val index: Int) : PlayerUiIntent
    public data class RemoveFromQueue(public val index: Int) : PlayerUiIntent
    public data class SetQueueSheetVisible(public val visible: Boolean) : PlayerUiIntent
    public data class SetSleepTimer(public val durationMs: Long?) : PlayerUiIntent
    public data class SetSleepAfterCurrentTrack(public val enabled: Boolean) : PlayerUiIntent
}

@HiltViewModel
public class PlayerViewModel @Inject constructor(
    private val playbackController: PlaybackController,
    audioEngineController: AudioEngineController,
) : ViewModel() {

    private val showQueueSheetFlow = MutableStateFlow(false)
    private val initialSignalPath = runCatching { audioEngineController.currentSignalPath() }.getOrNull()

    public val uiState: StateFlow<PlayerUiState> = combine(
        playbackController.state,
        showQueueSheetFlow,
        playbackController.sleepTimerState.onStart { emit(SleepTimerState()) },
    ) { playbackState, showQueueSheet, sleepTimerState ->
        PlayerUiState(
            playbackState = playbackState,
            signalPath = initialSignalPath,
            sleepTimerState = sleepTimerState,
            showQueueSheet = showQueueSheet,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlayerUiState(signalPath = initialSignalPath),
    )

    public fun onIntent(intent: PlayerUiIntent) {
        when (intent) {
            PlayerUiIntent.TogglePlayPause -> playbackController.playPause()
            is PlayerUiIntent.SeekTo -> playbackController.seekTo(intent.positionMs)
            PlayerUiIntent.SkipNext -> playbackController.skipNext()
            PlayerUiIntent.SkipPrevious -> playbackController.skipPrevious()
            PlayerUiIntent.ToggleShuffle -> playbackController.toggleShuffle()
            PlayerUiIntent.CycleRepeatMode -> playbackController.cycleRepeatMode()
            is PlayerUiIntent.PlayFromQueueIndex -> playbackController.playFromQueueIndex(intent.index)
            is PlayerUiIntent.RemoveFromQueue -> playbackController.removeFromQueue(intent.index)
            is PlayerUiIntent.SetQueueSheetVisible -> showQueueSheetFlow.value = intent.visible
            is PlayerUiIntent.SetSleepTimer -> playbackController.setSleepTimer(intent.durationMs)
            is PlayerUiIntent.SetSleepAfterCurrentTrack ->
                playbackController.setSleepAfterCurrentTrack(intent.enabled)
        }
    }
}
