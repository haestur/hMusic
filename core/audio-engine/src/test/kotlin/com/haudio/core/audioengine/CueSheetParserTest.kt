package com.haudio.core.audioengine

import com.haudio.core.model.AudioTrack
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CueSheetParserTest {

    @Test
    fun `parses cue tracks and computes accurate millisecond boundaries`() {
        val cue = """
            REM GENRE Progressive Rock
            REM DATE 1973
            PERFORMER "Pink Floyd"
            TITLE "The Dark Side of the Moon"
            FILE "DSOTM.flac" WAVE
              TRACK 01 AUDIO
                TITLE "Speak to Me"
                INDEX 01 00:00:00
              TRACK 02 AUDIO
                TITLE "Breathe"
                INDEX 00 01:08:00
                INDEX 01 01:10:37
              TRACK 03 AUDIO
                TITLE "On the Run"
                PERFORMER "Waters / Gilmour"
                INDEX 01 03:58:00
        """.trimIndent()

        val parsed = CueSheetParser.parse(cue)
        assertEquals("The Dark Side of the Moon", parsed.albumTitle)
        assertEquals("Pink Floyd", parsed.performer)
        assertEquals(1973, parsed.year)
        assertEquals("Progressive Rock", parsed.genre)
        assertEquals(3, parsed.tracks.size)
        assertEquals(0L, parsed.tracks[0].startTimeMs)
        assertEquals(70_493L, parsed.tracks[1].startTimeMs)
        assertEquals(238_000L, parsed.tracks[2].startTimeMs)

        val imageTrack = AudioTrack(
            id = "img_1",
            uri = "content://media/external/audio/media/42",
            filePath = "/Music/DSOTM.flac",
            title = "DSOTM",
            artist = "Pink Floyd",
            album = "DSOTM",
            durationMs = 400_000L,
            format = "FLAC",
            sampleRateHz = 44_100,
            bitDepth = 16,
        )
        val expanded = CueSheetParser.expandTrackWithCue(imageTrack, parsed)
        assertEquals(3, expanded.size)
        assertEquals("Speak to Me", expanded[0].title)
        assertEquals(0L, expanded[0].cueStartMs)
        assertEquals(70_493L, expanded[0].cueEndMs)
        assertEquals(70_493L, expanded[0].durationMs)

        assertEquals("Waters / Gilmour", expanded[2].artist)
        assertEquals(238_000L, expanded[2].cueStartMs)
        assertEquals(400_000L, expanded[2].cueEndMs)
        assertEquals(162_000L, expanded[2].durationMs)
    }
}
