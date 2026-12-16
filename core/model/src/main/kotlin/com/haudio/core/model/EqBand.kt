package com.haudio.core.model

import kotlinx.serialization.Serializable

@Serializable
public enum class EqFilterType(public val nativeCode: Int) {
    PEAKING(0),
    LOW_SHELF(1),
    HIGH_SHELF(2),
    LOW_PASS(3),
    HIGH_PASS(4),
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
