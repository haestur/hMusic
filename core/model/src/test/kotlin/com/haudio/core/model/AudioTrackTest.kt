package com.haudio.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class AudioTrackTest {

    @Test
    fun `audio track preserves metadata and default local source`() {
        val track = AudioTrack(
            id = "track-1",
            title = "Example Track",
            artist = "Example Artist",
            album = "Example Album",
            durationMs = 240_000L,
            sampleRateHz = 96_000,
            bitDepth = 24,
            channels = 2,
            codec = "FLAC",
            sourceUri = "file:///music/example.flac",
        )

        assertEquals("local", track.sourceId)
        assertEquals(96_000, track.sampleRateHz)
        assertEquals(24, track.bitDepth)
    }

    @Test
    fun `stream descriptor defaults to non-lossless with empty headers`() {
        val stream = StreamDescriptor(
            trackId = "track-1",
            uri = "https://example.com/stream",
        )

        assertFalse(stream.isLossless)
        assertEquals(emptyMap<String, String>(), stream.headers)
    }
}
