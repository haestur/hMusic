package com.haudio.feature.library.scanner

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream

class AudioFormatMetadataParserTest {

    @Test
    fun `parses flac streaminfo sample rate and bit depth`() {
        // Minimal FLAC header: "fLaC" + block header (type 0, length 34) + 18-byte streaminfo prefix
        val bytes = ByteArray(42)
        bytes[0] = 'f'.code.toByte()
        bytes[1] = 'L'.code.toByte()
        bytes[2] = 'a'.code.toByte()
        bytes[3] = 'C'.code.toByte()
        bytes[4] = 0x00 // STREAMINFO

        // Encode 96000 Hz (0x17700), 2 channels (1 stored), 24-bit (23 stored)
        // 20 bits sampleRate: 0x17700 -> b18=0x17, b19=0x70, top nibble of b20=0x0
        // channels-1 = 1 -> bits 3..1 = 0b001 = 0x02
        // bps-1 = 23 = 0b10111 -> bit0 of b20 = 1, top 4 bits of b21 = 0b0111 = 0x70
        bytes[18] = 0x17
        bytes[19] = 0x70
        bytes[20] = 0x03
        bytes[21] = 0x70

        val info = AudioFormatMetadataParser.parseHeaderInfo(
            inputStream = ByteArrayInputStream(bytes),
            format = "FLAC",
        )

        assertEquals(96_000, info.sampleRateHz)
        assertEquals(2, info.channels)
        assertEquals(24, info.bitDepth)
    }

    @Test
    fun `recognizes lossless and lossy audio formats`() {
        assertTrue(AudioFormatMetadataParser.isSupportedAudioFile("song.opus", null))
        assertEquals("FLAC", AudioFormatMetadataParser.normalizeFormat("/music/a.flac", "audio/flac"))
        assertEquals("OPUS", AudioFormatMetadataParser.normalizeFormat("/music/b.opus", "audio/opus"))
        assertEquals("WAV", AudioFormatMetadataParser.normalizeFormat("/music/c.wav", "audio/wav"))
    }
}
