package com.haudio.core.network

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class RadioIcyParserTest {

    @Test
    fun `parses StreamTitle into artist and title`() {
        val parsed = RadioIcyStreamReader.parseMetadataString(
            raw = "StreamTitle='Boards of Canada - Roygbiv';StreamUrl='http://example.com';",
            stationName = "SomaFM",
            bitrateKbps = 192,
        )
        assertEquals("Boards of Canada - Roygbiv", parsed?.streamTitle)
        assertEquals("Boards of Canada", parsed?.artist)
        assertEquals("Roygbiv", parsed?.title)
        assertEquals("SomaFM", parsed?.stationName)
        assertEquals(192, parsed?.bitrateKbps)
    }

    @Test
    fun `returns null when StreamTitle is empty`() {
        assertNull(RadioIcyStreamReader.parseMetadataString("StreamTitle='';"))
    }
}
