package com.haudio.core.model

import kotlinx.serialization.Serializable

@Serializable
public data class SignalPath(
    public val sourceDescription: String,
    public val dspStages: List<String>,
    public val outputDescription: String,
    public val isBitPerfect: Boolean,
)
