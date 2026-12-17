package com.haudio.core.model

import kotlinx.serialization.Serializable

@Serializable
public enum class RepeatMode {
    OFF,
    ALL,
    ONE,
}

@Serializable
public data class SleepTimerState(
    public val remainingMs: Long = 0L,
    public val stopAfterCurrentTrack: Boolean = false,
) {
    public val isActive: Boolean
        get() = remainingMs > 0L || stopAfterCurrentTrack
}

@Serializable
public data class PlaybackSessionSnapshot(
    public val queueTrackIds: List<String> = emptyList(),
    public val currentIndex: Int = 0,
    public val positionMs: Long = 0L,
    public val repeatMode: RepeatMode = RepeatMode.OFF,
    public val shuffleEnabled: Boolean = false,
)

@Serializable
public data class PlaybackState(
    public val currentTrack: AudioTrack? = null,
    public val queue: List<AudioTrack> = emptyList(),
    public val currentIndex: Int = -1,
    public val isPlaying: Boolean = false,
    public val positionMs: Long = 0L,
    public val durationMs: Long = 0L,
    public val repeatMode: RepeatMode = RepeatMode.OFF,
    public val shuffleEnabled: Boolean = false,
    public val audioSessionId: Int = 0,
)
