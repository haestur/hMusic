package com.haudio.core.model

import kotlinx.serialization.Serializable

@Serializable
public data class AudioTrack(
    public val id: String,
    public val title: String,
    public val artist: String,
    public val album: String,
    public val durationMs: Long,
    public val sampleRateHz: Int,
    public val bitDepth: Int,
    public val channels: Int,
    public val codec: String,
    public val sourceUri: String,
    public val sourceId: String = "local",
)
