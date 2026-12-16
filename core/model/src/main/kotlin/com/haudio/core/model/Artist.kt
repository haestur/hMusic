package com.haudio.core.model

import kotlinx.serialization.Serializable

@Serializable
public data class Artist(
    public val id: String,
    public val name: String,
    public val albumCount: Int,
    public val trackCount: Int,
)
