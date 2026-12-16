package com.haudio.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class AudioTrackTest {

    @Test
    fun `audio track preserves metadata and default local source`() {
        val track = AudioTrack(
            id = "track-1",
            uri = "content://media/external/audio/media/1",
            filePath = "/storage/emulated/0/Music/example.flac",
            title = "Example Track",
            artist = "Example Artist",
            album = "Example Album",
            durationMs = 240_000L,
            sampleRateHz = 96_000,
            bitDepth = 24,
            format = "FLAC",
        )

        assertEquals(AudioTrack.LOCAL_SOURCE_ID, track.sourceId)
        assertEquals(96_000, track.sampleRateHz)
        assertEquals(24, track.bitDepth)
        assertEquals("FLAC", track.format)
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
