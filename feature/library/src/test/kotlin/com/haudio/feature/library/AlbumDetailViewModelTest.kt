package com.haudio.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.TrackEntity
import com.haudio.core.model.Album
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.UserPreferences
import com.haudio.core.source.api.UserPreferencesRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AlbumDetailViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val viewModelStore = ViewModelStore()
    private val trackDao: TrackDao = mockk(relaxed = true)
    private val playlistDao: PlaylistDao = mockk(relaxed = true)
    private val preferencesRepository: UserPreferencesRepository = mockk(relaxed = true)
    private val playbackController: PlaybackController = mockk(relaxed = true)

    private val targetAlbumId = Album.createId("Discovery", "Daft Punk")

    private val trackEntities = listOf(
        TrackEntity(
            id = "t2",
            uri = "content://2",
            filePath = "/Music/Discovery/02.flac",
            title = "Aerodynamic",
            artist = "Daft Punk",
            album = "Discovery",
            albumArtist = "Daft Punk",
            durationMs = 212_000L,
            trackNumber = 2,
            discNumber = 1,
            year = 2001,
            genre = "Electronic",
            bitrateKbps = 2400,
            sampleRateHz = 96_000,
            bitDepth = 24,
            format = "FLAC",
            sizeBytes = 60_000_000L,
            dateAddedEpochSec = 100L,
            albumArtUri = "content://art/1",
            sourceId = AudioTrack.LOCAL_SOURCE_ID,
        ),
        TrackEntity(
            id = "t1",
            uri = "content://1",
            filePath = "/Music/Discovery/01.flac",
            title = "One More Time",
            artist = "Daft Punk",
            album = "Discovery",
            albumArtist = "Daft Punk",
            durationMs = 320_000L,
            trackNumber = 1,
            discNumber = 1,
            year = 2001,
            genre = "Electronic",
            bitrateKbps = 1411,
            sampleRateHz = 44_100,
            bitDepth = 16,
            format = "FLAC",
            sizeBytes = 40_000_000L,
            dateAddedEpochSec = 100L,
            albumArtUri = "content://art/1",
            sourceId = AudioTrack.LOCAL_SOURCE_ID,
        ),
        TrackEntity(
            id = "other",
            uri = "content://3",
            filePath = "/Music/Other/01.mp3",
            title = "Other Track",
            artist = "Other Artist",
            album = "Other Album",
            albumArtist = "Other Artist",
            durationMs = 180_000L,
            trackNumber = 1,
            discNumber = 1,
            year = 2020,
            genre = "Pop",
            bitrateKbps = 320,
            sampleRateHz = 44_100,
            bitDepth = 16,
            format = "MP3",
            sizeBytes = 8_000_000L,
            dateAddedEpochSec = 100L,
            albumArtUri = null,
            sourceId = AudioTrack.LOCAL_SOURCE_ID,
        ),
    )

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { preferencesRepository.preferences } returns MutableStateFlow(UserPreferences())
        every { trackDao.observeTracks(any(), any(), any()) } returns flowOf(trackEntities)
        every { playlistDao.observePlaylistsWithCount() } returns flowOf(emptyList())
    }

    @AfterEach
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `filters album tracks sorts by disc and track number and plays queue`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            var state = awaitItem()
            if (state.isLoading) {
                state = awaitItem()
            }

            assertEquals("Discovery", state.album?.title)
            assertEquals(listOf("One More Time", "Aerodynamic"), state.tracks.map { it.title })
            assertEquals("FLAC • 24-bit / 96 kHz", state.qualitySummary)

            viewModel.onIntent(AlbumDetailUiIntent.PlayAlbum)
            verify(exactly = 1) {
                playbackController.playQueue(
                    tracks = state.tracks,
                    startIndex = 0,
                    shuffle = false,
                )
            }

            viewModel.onIntent(AlbumDetailUiIntent.ShuffleAlbum)
            verify(exactly = 1) {
                playbackController.playQueue(
                    tracks = state.tracks,
                    startIndex = any(),
                    shuffle = true,
                )
            }

            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createViewModel(): AlbumDetailViewModel {
        val savedStateHandle = SavedStateHandle(mapOf(AlbumDetailViewModel.ARG_ALBUM_ID to targetAlbumId))
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AlbumDetailViewModel(
                savedStateHandle = savedStateHandle,
                trackDao = trackDao,
                playlistDao = playlistDao,
                userPreferencesRepository = preferencesRepository,
                playbackController = playbackController,
                ioDispatcher = testDispatcher,
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)[AlbumDetailViewModel::class.java]
    }
}
