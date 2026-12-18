package com.haudio.core.audioengine

import com.haudio.core.model.AudioTrack
import com.haudio.core.model.PlaybackState
import com.haudio.core.model.SleepTimerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

public interface PlaybackController {
    public val state: StateFlow<PlaybackState>
    public val sleepTimerState: StateFlow<SleepTimerState>
        get() = DEFAULT_SLEEP_TIMER_FLOW

    public fun playQueue(
        tracks: List<AudioTrack>,
        startIndex: Int = 0,
        shuffle: Boolean = false,
    )

    public fun playNext(track: AudioTrack)

    public fun addToQueue(track: AudioTrack)

    public fun playPause()

    public fun seekTo(positionMs: Long)

    public fun skipNext()

    public fun skipPrevious()

    public fun toggleShuffle()

    public fun cycleRepeatMode()

    public fun playFromQueueIndex(index: Int)

    public fun removeFromQueue(index: Int)

    public fun setSleepTimer(durationMs: Long?) {}

    public fun setSleepAfterCurrentTrack(enabled: Boolean) {}

    public fun refreshTrackMetadata(trackId: String) {}

    private companion object {
        private val DEFAULT_SLEEP_TIMER_FLOW: StateFlow<SleepTimerState> =
            MutableStateFlow(SleepTimerState())
    }
}
