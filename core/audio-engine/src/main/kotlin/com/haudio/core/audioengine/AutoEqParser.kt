package com.haudio.core.audioengine

import com.haudio.core.model.DspSettings
import com.haudio.core.model.EqFilterType
import com.haudio.core.model.PeqBand

public data class AutoEqProfile(
    public val preampDb: Float,
    public val bands: List<PeqBand>,
)

public object AutoEqParser {

    private val preampRegex = Regex("""^Preamp:\s*([+-]?\d+(?:\.\d+)?)\s*dB""", RegexOption.IGNORE_CASE)
    private val filterRegex = Regex(
        """^Filter\s+\d+:\s*(ON|OFF)\s+(PK|LSC|HSC|LP|LPQ|HP|HPQ)\s+Fc\s+(\d+(?:\.\d+)?)\s*Hz\s+Gain\s+([+-]?\d+(?:\.\d+)?)\s*dB\s+Q\s+(\d+(?:\.\d+)?)""",
        RegexOption.IGNORE_CASE,
    )

    public fun parse(rawText: String): AutoEqProfile {
        var preampDb = 0f
        val parsedBands = mutableListOf<PeqBand>()

        rawText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .forEach { line ->
                preampRegex.find(line)?.let { match ->
                    preampDb = (match.groupValues[1].toFloatOrNull() ?: 0f)
                        .coerceIn(DspSettings.MIN_GAIN_DB, DspSettings.MAX_GAIN_DB)
                    return@forEach
                }

                filterRegex.find(line)?.let { match ->
                    if (parsedBands.size >= DspSettings.MAX_PEQ_BANDS) return@forEach
                    val enabled = match.groupValues[1].equals("ON", ignoreCase = true)
                    val type = when (match.groupValues[2].uppercase()) {
                        "LSC" -> EqFilterType.LOW_SHELF
                        "HSC" -> EqFilterType.HIGH_SHELF
                        "LP", "LPQ" -> EqFilterType.LOW_PASS
                        "HP", "HPQ" -> EqFilterType.HIGH_PASS
                        else -> EqFilterType.PEAKING
                    }
                    val freq = (match.groupValues[3].toFloatOrNull() ?: 1000f)
                        .coerceIn(DspSettings.MIN_PEQ_FREQ_HZ, DspSettings.MAX_PEQ_FREQ_HZ)
                    val gain = (match.groupValues[4].toFloatOrNull() ?: 0f)
                        .coerceIn(DspSettings.MIN_GAIN_DB, DspSettings.MAX_GAIN_DB)
                    val q = (match.groupValues[5].toFloatOrNull() ?: 1.41f)
                        .coerceIn(DspSettings.MIN_Q_FACTOR, DspSettings.MAX_Q_FACTOR)

                    parsedBands += PeqBand(
                        frequencyHz = freq,
                        gainDb = gain,
                        qFactor = q,
                        filterType = type,
                        enabled = enabled,
                    )
                }
            }

        return AutoEqProfile(
            preampDb = preampDb,
            bands = parsedBands,
        )
    }
}
