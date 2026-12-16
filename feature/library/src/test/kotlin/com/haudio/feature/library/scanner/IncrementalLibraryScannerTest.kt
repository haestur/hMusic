package com.haudio.feature.library.scanner

import app.cash.turbine.test
import com.haudio.core.database.dao.FolderDao
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.TrackEntity
import com.haudio.core.database.entity.WatchedFolderEntity
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.LibraryScanState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class IncrementalLibraryScannerTest {

    private val mediaSourceReader: MediaSourceReader = mockk()
    private val trackDao: TrackDao = mockk()
    private val folderDao: FolderDao = mockk()

    @Test
    fun `scan deduplicates MediaStore and SAF tracks and syncs removed items`() = runTest {
        val msTrack = sampleTrack(
            id = "ms_1",
            uri = "content://media/external/audio/media/1",
            filePath = "/Music/Track1.flac",
            title = "Track 1",
        )
        val duplicateSafTrack = sampleTrack(
            id = "saf_1",
            uri = "content://tree/doc/1",
            filePath = "/Music/Track1.flac",
            title = "Track 1",
        )
        val uniqueSafTrack = sampleTrack(
            id = "saf_2",
            uri = "content://tree/doc/2",
            filePath = "/Music/Track2.opus",
            title = "Track 2",
        )

        coEvery { mediaSourceReader.readMediaStoreTracks() } returns listOf(msTrack)
        coEvery { folderDao.getAllOnce() } returns listOf(
            WatchedFolderEntity(
                uri = "content://tree/root",
                name = "Music",
                displayPath = "/Music",
                isSafTree = true,
                addedAtEpochSec = 100L,
            ),
        )
        coEvery { mediaSourceReader.readSafTreeTracks("content://tree/root") } returns listOf(
            duplicateSafTrack,
            uniqueSafTrack,
        )

        val syncedSlot = slot<List<TrackEntity>>()
        coEvery {
            trackDao.syncSourceTracks(
                sourceId = AudioTrack.LOCAL_SOURCE_ID,
                incomingTracks = capture(syncedSlot),
            )
        } returns 2

        val scanner = IncrementalLibraryScanner(
            mediaSourceReader = mediaSourceReader,
            trackDao = trackDao,
            folderDao = folderDao,
        )

        scanner.scanState.test {
            assertEquals(LibraryScanState.Idle, awaitItem())

            val result = scanner.scan()

            var latest = awaitItem()
            while (latest is LibraryScanState.Scanning) {
                latest = awaitItem()
            }

            assertEquals(LibraryScanState.Completed(addedOrUpdatedCount = 2, removedCount = 2), result)
            assertEquals(result, latest)
            assertEquals(listOf("ms_1", "saf_2"), syncedSlot.captured.map { it.id })
        }

        coVerify(exactly = 1) { trackDao.syncSourceTracks(AudioTrack.LOCAL_SOURCE_ID, any()) }
    }

    @Test
    fun `scan emits error state when reader throws exception`() = runTest {
        coEvery { mediaSourceReader.readMediaStoreTracks() } throws IllegalStateException("Storage unavailable")

        val scanner = IncrementalLibraryScanner(
            mediaSourceReader = mediaSourceReader,
            trackDao = trackDao,
            folderDao = folderDao,
        )

        val result = scanner.scan()

        assertTrue(result is LibraryScanState.Error)
        assertEquals("Storage unavailable", (result as LibraryScanState.Error).message)
    }

    private fun sampleTrack(
        id: String,
        uri: String,
        filePath: String,
        title: String,
    ) = AudioTrack(
        id = id,
        uri = uri,
        filePath = filePath,
        title = title,
        artist = "Artist",
        album = "Album",
        durationMs = 180_000L,
        format = "FLAC",
    )
}
