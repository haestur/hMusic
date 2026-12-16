package com.haudio.core.model

import kotlinx.serialization.Serializable

@Serializable
public data class AudioFolder(
    public val id: String,
    public val uri: String,
    public val name: String,
    public val path: String,
    public val trackCount: Int,
    public val isSafTree: Boolean,
    public val addedAtEpochSec: Long = 0L,
)
