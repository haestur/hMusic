package com.haudio.core.model

import kotlinx.serialization.Serializable

@Serializable
public data class Playlist(
    public val id: Long,
    public val name: String,
    public val trackCount: Int,
    public val createdAtEpochSec: Long,
    public val updatedAtEpochSec: Long,
    public val totalDurationMs: Long = 0L,
    public val artworkUris: List<String> = emptyList(),
)
