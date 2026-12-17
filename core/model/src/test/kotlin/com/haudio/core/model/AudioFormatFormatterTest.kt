package com.haudio.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AudioFormatFormatterTest {

    @Test
    fun `formats Hz, kHz without trailing zero, and DSD MHz consistently`() {
        assertEquals("", AudioFormatFormatter.formatSampleRate(0))
        assertEquals("800 Hz", AudioFormatFormatter.formatSampleRate(800))
        assertEquals("44.1 kHz", AudioFormatFormatter.formatSampleRate(44_100))
        assertEquals("48 kHz", AudioFormatFormatter.formatSampleRate(48_000))
        assertEquals("88.2 kHz", AudioFormatFormatter.formatSampleRate(88_200))
        assertEquals("96 kHz", AudioFormatFormatter.formatSampleRate(96_000))
        assertEquals("192 kHz", AudioFormatFormatter.formatSampleRate(192_000))
        assertEquals("2.8 MHz", AudioFormatFormatter.formatSampleRate(2_822_400))
    }

    @Test
    fun `formats track quality badge with bit depth and sample rate`() {
        val flacHiRes = AudioTrack(
            id = "1",
            uri = "file:///1.flac",
            filePath = "/1.flac",
            title = "HiRes",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            format = "FLAC",
            bitDepth = 24,
            sampleRateHz = 96_000,
        )
        assertEquals("FLAC • 24-bit / 96 kHz", AudioFormatFormatter.formatTrackQualityBadge(flacHiRes))

        val alacCd = flacHiRes.copy(format = "ALAC", bitDepth = 16, sampleRateHz = 44_100)
        assertEquals("ALAC • 16-bit / 44.1 kHz", AudioFormatFormatter.formatTrackQualityBadge(alacCd))
    }
}
