package com.haudio.feature.tageditor

import android.content.IntentSender
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.TrackEntity
import com.haudio.core.model.Album
import com.haudio.core.tags.AudioTagMetadata
import com.haudio.core.tags.TagRepository
import com.haudio.core.tags.TagWriteOutcome
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TagEditorViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val viewModelStore = ViewModelStore()

    private val tagRepository: TagRepository = mockk(relaxed = true)
    private val trackDao: TrackDao = mockk(relaxed = true)
    private val playbackController: PlaybackController = mockk(relaxed = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { tagRepository.backendInfo() } returns "TagLib 1.13.1"
        every { tagRepository.createBatchWritePermissionRequest(any()) } returns null
    }

    @AfterEach
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `loads single track writes tags atomically and syncs Room entity`() = runTest(testDispatcher) {
        val entity = sampleTrackEntity("t1", "Old Title", "Old Artist", "Album A")
        coEvery { trackDao.getTrackById("t1") } returns entity
        coEvery { tagRepository.readTags(any()) } returns AudioTagMetadata(
            title = "Old Title",
            artist = "Old Artist",
            album = "Album A",
            year = 2020,
            genre = "Electronic",
            lyrics = "Line 1",
        )
        coEvery { tagRepository.writeTagsDetailed(any(), any()) } returns TagWriteOutcome.Success

        val viewModel = createViewModel(trackId = "t1")

        viewModel.uiState.test {
            val initial = expectMostRecentItem()
            assertFalse(initial.isBatchMode)
            assertEquals("Old Title", initial.title)

            viewModel.onIntent(TagEditorUiIntent.UpdateTitle("New Title"))
            viewModel.onIntent(TagEditorUiIntent.UpdateYear("2024"))
            viewModel.onIntent(TagEditorUiIntent.UpdateLyrics("Updated Lyrics"))
            viewModel.onIntent(TagEditorUiIntent.Save)

            val saved = expectMostRecentItem()
            assertFalse(saved.isSaving)
            assertTrue(saved.saveResultMessage?.contains("Сохранено атомарно (1 трек.)") == true)

            coVerify(exactly = 1) {
                tagRepository.writeTagsDetailed(
                    match { it.id == "t1" },
                    match { it.title == "New Title" && it.year == 2024 && it.lyrics == "Updated Lyrics" },
                )
            }
            coVerify(exactly = 1) {
                trackDao.upsertAll(match { it.size == 1 && it.first().title == "New Title" && it.first().coverVersion > 0L })
            }
            verify(exactly = 1) { playbackController.refreshTrackMetadata("t1") }
            assertTrue(saved.lastSavedEpochMs > 0L)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `batch edits all album tracks preserving individual track titles`() = runTest(testDispatcher) {
        val t1 = sampleTrackEntity("t1", "Opening", "Artist", "Shared Album")
        val t2 = sampleTrackEntity("t2", "Finale", "Artist", "Shared Album")
        val albumId = Album.createId("Shared Album", "Artist")
        coEvery { trackDao.getAllTracksOnce(0L) } returns listOf(t1, t2)
        coEvery { tagRepository.readTags(any()) } returns AudioTagMetadata(
            title = "Opening",
            artist = "Artist",
            album = "Shared Album",
            year = 2022,
        )
        coEvery { tagRepository.writeTagsDetailed(any(), any()) } returns TagWriteOutcome.Success

        val viewModel = createViewModel(albumId = albumId)

        viewModel.uiState.test {
            val loaded = expectMostRecentItem()
            assertTrue(loaded.isBatchMode)
            assertEquals(2, loaded.targetTracks.size)

            viewModel.onIntent(TagEditorUiIntent.UpdateGenre("Post-Rock"))
            viewModel.onIntent(TagEditorUiIntent.Save)

            val saved = expectMostRecentItem()
            assertTrue(saved.saveResultMessage?.contains("2 трек.") == true)

            coVerify(exactly = 2) { tagRepository.writeTagsDetailed(any(), match { it.genre == "Post-Rock" }) }
            coVerify(exactly = 1) {
                trackDao.upsertAll(
                    match { list ->
                        list.size == 2 && list[0].title == "Opening" && list[1].title == "Finale"
                    },
                )
            }

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `requests MediaStore write permission retries on grant and reports denial`() = runTest(testDispatcher) {
        val entity = sampleTrackEntity("t1", "Locked Song", "Artist", "Album")
        val mockSender: IntentSender = mockk(relaxed = true)
        coEvery { trackDao.getTrackById("t1") } returns entity
        coEvery { tagRepository.readTags(any()) } returns AudioTagMetadata(
            title = "Locked Song",
            artist = "Artist",
            album = "Album",
        )
        every { tagRepository.createBatchWritePermissionRequest(any()) } returns mockSender
        coEvery { tagRepository.writeTagsDetailed(any(), any()) } returns TagWriteOutcome.Success

        val viewModel = createViewModel(trackId = "t1")

        viewModel.uiState.test {
            expectMostRecentItem()

            viewModel.onIntent(TagEditorUiIntent.Save)
            val awaitingPermission = expectMostRecentItem()
            assertNotNull(awaitingPermission.pendingWritePermissionSender)

            viewModel.onIntent(TagEditorUiIntent.WritePermissionDenied())
            val denied = expectMostRecentItem()
            assertNull(denied.pendingWritePermissionSender)
            assertEquals("Доступ к записи отклонен пользователем", denied.saveResultMessage)

            viewModel.onIntent(TagEditorUiIntent.WritePermissionGranted)
            val retried = expectMostRecentItem()
            assertNull(retried.pendingWritePermissionSender)
            assertTrue(retried.saveResultMessage?.contains("Сохранено атомарно (1 трек.)") == true)

            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun sampleTrackEntity(id: String, title: String, artist: String, album: String) = TrackEntity(
        id = id,
        uri = "file:///Music/$id.flac",
        filePath = "/Music/$id.flac",
        title = title,
        artist = artist,
        album = album,
        albumArtist = artist,
        durationMs = 180_000L,
        trackNumber = 1,
        discNumber = 1,
        year = 2020,
        genre = "Ambient",
        bitrateKbps = 1411,
        sampleRateHz = 44_100,
        bitDepth = 16,
        format = "FLAC",
        sizeBytes = 20_000_000L,
        dateAddedEpochSec = 1_700_000_000L,
        albumArtUri = null,
        sourceId = "local",
    )

    private fun createViewModel(trackId: String = "", albumId: String = ""): TagEditorViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = TagEditorViewModel(
                savedStateHandle = SavedStateHandle(
                    mapOf(
                        TagEditorViewModel.ARG_TRACK_ID to trackId,
                        TagEditorViewModel.ARG_ALBUM_ID to albumId,
                    ),
                ),
                tagRepository = tagRepository,
                trackDao = trackDao,
                playbackController = playbackController,
                ioDispatcher = testDispatcher,
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)[TagEditorViewModel::class.java]
    }
}
