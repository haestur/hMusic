package com.haudio.core.audioengine

import com.haudio.core.model.EqFilterType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AutoEqParserTest {

    @Test
    fun `parses GraphicEQ AutoEq parametric filters and clamps limits`() {
        val raw = """
            Preamp: -6.4 dB
            Filter 1: ON LSC Fc 105 Hz Gain 4.5 dB Q 0.70
            Filter 2: ON PK Fc 2400 Hz Gain -3.2 dB Q 2.10
            Filter 3: OFF HSC Fc 8500 Hz Gain 2.0 dB Q 0.71
            Filter 4: ON LPQ Fc 18000 Hz Gain 0.0 dB Q 0.71
            Filter 5: ON HP Fc 25 Hz Gain 0.0 dB Q 0.71
        """.trimIndent()

        val profile = AutoEqParser.parse(raw)
        assertEquals(-6.4f, profile.preampDb, 0.01f)
        assertEquals(5, profile.bands.size)

        assertEquals(EqFilterType.LOW_SHELF, profile.bands[0].filterType)
        assertTrue(profile.bands[0].enabled)
        assertEquals(105f, profile.bands[0].frequencyHz, 0.1f)
        assertEquals(4.5f, profile.bands[0].gainDb, 0.01f)

        assertEquals(EqFilterType.PEAKING, profile.bands[1].filterType)
        assertEquals(-3.2f, profile.bands[1].gainDb, 0.01f)

        assertEquals(EqFilterType.HIGH_SHELF, profile.bands[2].filterType)
        assertEquals(false, profile.bands[2].enabled)

        assertEquals(EqFilterType.LOW_PASS, profile.bands[3].filterType)
        assertEquals(EqFilterType.HIGH_PASS, profile.bands[4].filterType)
    }
}
