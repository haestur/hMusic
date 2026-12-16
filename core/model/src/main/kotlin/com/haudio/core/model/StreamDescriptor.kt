package com.haudio.core.model

import kotlinx.serialization.Serializable

@Serializable
public data class StreamDescriptor(
    public val trackId: String,
    public val uri: String,
    public val headers: Map<String, String> = emptyMap(),
    public val mimeType: String? = null,
    public val bitrateKbps: Int? = null,
    public val isLossless: Boolean = false,
)
