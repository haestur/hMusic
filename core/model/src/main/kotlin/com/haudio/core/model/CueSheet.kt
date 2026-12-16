package com.haudio.core.model

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.serialization.Serializable

@Serializable
public data class CueTrack(
    public val trackNumber: Int,
    public val title: String,
    public val performer: String,
    public val fileName: String,
    public val startTimeMs: Long,
)

@Serializable
public data class CueSheet(
    public val albumTitle: String,
    public val performer: String,
    public val year: Int = 0,
    public val genre: String = "",
    public val tracks: ImmutableList<CueTrack> = persistentListOf(),
)
