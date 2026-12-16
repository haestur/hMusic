package com.haudio.core.model

import kotlinx.serialization.Serializable

@Serializable
public data class Album(
    public val id: String,
    public val title: String,
    public val artist: String,
    public val year: Int = 0,
    public val trackCount: Int,
    public val totalDurationMs: Long = 0L,
    public val albumArtUri: String? = null,
)
