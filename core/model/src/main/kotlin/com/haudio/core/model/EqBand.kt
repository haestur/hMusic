package com.haudio.core.model

import kotlinx.serialization.Serializable

@Serializable
public enum class EqFilterType {
    PEAKING,
    LOW_SHELF,
    HIGH_SHELF,
    LOW_PASS,
    HIGH_PASS,
}

@Serializable
public data class EqBand(
    public val index: Int,
    public val frequencyHz: Double,
    public val gainDb: Double,
    public val qFactor: Double = 1.0,
    public val filterType: EqFilterType = EqFilterType.PEAKING,
    public val enabled: Boolean = true,
)
