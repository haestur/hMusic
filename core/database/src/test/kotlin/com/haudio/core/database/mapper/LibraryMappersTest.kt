package com.haudio.core.database.mapper

import com.haudio.core.database.dao.PlaylistWithTrackCount
import com.haudio.core.database.entity.WatchedFolderEntity
import com.haudio.core.model.AudioTrack
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LibraryMappersTest {

    @Test
    fun `track domain to entity and back preserves all fields`() {
        val original = AudioTrack(
            id = "ms_42",
            uri = "content://media/external/audio/media/42",
            filePath = "/storage/emulated/0/Music/Lossless/test.flac",
            title = "Test Track",
            artist = "Test Artist",
            album = "Test Album",
            albumArtist = "Album Artist",
            durationMs = 315_000L,
            trackNumber = 4,
            discNumber = 1,
            year = 2024,
            genre = "Jazz",
            bitrateKbps = 1411,
            sampleRateHz = 96_000,
            bitDepth = 24,
            format = "FLAC",
            sizeBytes = 55_123_456L,
            dateAddedEpochSec = 1_700_000_000L,
            albumArtUri = "content://media/external/audio/albumart/12",
            sourceId = AudioTrack.LOCAL_SOURCE_ID,
        )

        val roundTrip = original.toEntity().toDomain()

        assertEquals(original, roundTrip)
    }

    @Test
    fun `playlist projection maps to domain playlist`() {
        val row = PlaylistWithTrackCount(
            id = 7L,
            name = "Hi-Res Favorites",
            createdAtEpochSec = 1_700_000_100L,
            updatedAtEpochSec = 1_700_000_200L,
            trackCount = 12,
        )

        val playlist = row.toDomain()

        assertEquals(7L, playlist.id)
        assertEquals("Hi-Res Favorites", playlist.name)
        assertEquals(12, playlist.trackCount)
        assertEquals(1_700_000_100L, playlist.createdAtEpochSec)
        assertEquals(1_700_000_200L, playlist.updatedAtEpochSec)
    }

    @Test
    fun `watched folder entity maps to audio folder with track count`() {
        val entity = WatchedFolderEntity(
            uri = "content://com.android.externalstorage.documents/tree/primary%3AMusic",
            name = "Music",
            displayPath = "/Music",
            isSafTree = true,
            addedAtEpochSec = 1_700_000_500L,
        )

        val folder = entity.toDomain(trackCount = 48)

        assertEquals(entity.uri, folder.id)
        assertEquals("Music", folder.name)
        assertEquals("/Music", folder.path)
        assertEquals(48, folder.trackCount)
        assertTrue(folder.isSafTree)
    }
}
