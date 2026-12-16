package com.haudio.core.audioengine

import com.haudio.core.model.AudioTrack
import com.haudio.core.model.PlaybackState
import kotlinx.coroutines.flow.StateFlow

public interface PlaybackController {
    public val state: StateFlow<PlaybackState>

    public fun playQueue(
        tracks: List<AudioTrack>,
        startIndex: Int = 0,
        shuffle: Boolean = false,
    )

    public fun playPause()

    public fun seekTo(positionMs: Long)

    public fun skipNext()

    public fun skipPrevious()

    public fun toggleShuffle()

    public fun cycleRepeatMode()

    public fun playFromQueueIndex(index: Int)

    public fun removeFromQueue(index: Int)
}
