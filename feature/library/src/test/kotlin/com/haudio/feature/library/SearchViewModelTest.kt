package com.haudio.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.TrackEntity
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.ShortTrackFilter
import com.haudio.core.model.UserPreferences
import com.haudio.core.source.api.UserPreferencesRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val viewModelStore = ViewModelStore()
    private val trackDao: TrackDao = mockk(relaxed = true)
    private val playlistDao: PlaylistDao = mockk(relaxed = true)
    private val preferencesRepository: UserPreferencesRepository = mockk(relaxed = true)
    private val playbackController: PlaybackController = mockk(relaxed = true)

    private val preferencesFlow = MutableStateFlow(UserPreferences())

    private val sampleTracks = listOf(
        TrackEntity(
            id = "1",
            uri = "content://1",
            filePath = "/Music/Miles/Blue.flac",
            title = "Blue in Green",
            artist = "Miles Davis",
            album = "Kind of Blue",
            albumArtist = "Miles Davis",
            durationMs = 327_000L,
            trackNumber = 3,
            discNumber = 1,
            year = 1959,
            genre = "Jazz",
            bitrateKbps = 1411,
            sampleRateHz = 96_000,
            bitDepth = 24,
            format = "FLAC",
            sizeBytes = 42_000_000L,
            dateAddedEpochSec = 100L,
            albumArtUri = null,
            sourceId = AudioTrack.LOCAL_SOURCE_ID,
        ),
        TrackEntity(
            id = "2",
            uri = "content://2",
            filePath = "/Music/Miles/ShortIntro.wav",
            title = "Miles Intro",
            artist = "Miles Davis",
            album = "Sketches",
            albumArtist = "Miles Davis",
            durationMs = 10_000L,
            trackNumber = 1,
            discNumber = 1,
            year = 1960,
            genre = "Jazz",
            bitrateKbps = 1411,
            sampleRateHz = 44_100,
            bitDepth = 16,
            format = "WAV",
            sizeBytes = 2_000_000L,
            dateAddedEpochSec = 90L,
            albumArtUri = null,
            sourceId = AudioTrack.LOCAL_SOURCE_ID,
        ),
    )

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { preferencesRepository.preferences } returns preferencesFlow
        every { playlistDao.observePlaylistsWithCount() } returns flowOf(emptyList())
        every { trackDao.observeTracks(any(), any(), any()) } answers {
            val query = firstArg<String>()
            val minDurationMs = thirdArg<Long>()
            val matched = sampleTracks.filter {
                it.durationMs >= minDurationMs &&
                    (
                        it.title.contains(query, ignoreCase = true) ||
                            it.artist.contains(query, ignoreCase = true) ||
                            it.album.contains(query, ignoreCase = true)
                        )
            }
            flowOf(matched)
        }
    }

    @AfterEach
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `debounces query emits grouped results and clears cleanly`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            val initial = awaitItem()
            assertEquals("", initial.query)
            assertTrue(initial.tracks.isEmpty())
            runCurrent()

            viewModel.onIntent(SearchUiIntent.UpdateQuery("Miles"))
            runCurrent()

            val typing = awaitItem()
            assertEquals("Miles", typing.query)
            assertTrue(typing.isSearching)

            // Before 200ms debounce expires, DAO query has not run yet.
            advanceTimeBy(100L)
            runCurrent()
            verify(exactly = 0) { trackDao.observeTracks("Miles", any(), any()) }

            // After debounce expires, results arrive.
            advanceTimeBy(SearchViewModel.SEARCH_DEBOUNCE_MS)
            advanceUntilIdle()

            var resultState = awaitItem()
            while (resultState.isSearching || resultState.tracks.isEmpty()) {
                resultState = awaitItem()
            }

            assertFalse(resultState.isSearching)
            assertEquals(2, resultState.tracks.size)
            assertEquals(2, resultState.albums.size)
            assertEquals(1, resultState.artists.size)

            viewModel.onIntent(SearchUiIntent.ClearQuery)
            advanceUntilIdle()

            var cleared = awaitItem()
            while (cleared.query.isNotEmpty() || cleared.tracks.isNotEmpty()) {
                cleared = awaitItem()
            }
            assertEquals("", cleared.query)
            assertTrue(cleared.tracks.isEmpty())
            assertTrue(cleared.albums.isEmpty())
            assertTrue(cleared.artists.isEmpty())

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `switches filters applies short track threshold and plays selected track`() = runTest(testDispatcher) {
        preferencesFlow.value = UserPreferences(shortTrackFilter = ShortTrackFilter.UNDER_15_SEC)
        val viewModel = createViewModel()

        viewModel.uiState.test {
            awaitItem()
            runCurrent()

            viewModel.onIntent(SearchUiIntent.SelectFilter(SearchFilter.ALBUMS))
            runCurrent()
            assertEquals(SearchFilter.ALBUMS, awaitItem().filter)

            viewModel.onIntent(SearchUiIntent.UpdateQuery("Miles"))
            advanceUntilIdle()

            var loaded = awaitItem()
            while (loaded.isSearching || loaded.tracks.isEmpty()) {
                loaded = awaitItem()
            }

            assertEquals(1, loaded.tracks.size)
            assertEquals("Blue in Green", loaded.tracks.single().title)

            val track = loaded.tracks.single()
            viewModel.onIntent(SearchUiIntent.PlayTrack(track))
            verify(exactly = 1) {
                playbackController.playQueue(
                    tracks = loaded.tracks,
                    startIndex = 0,
                    shuffle = false,
                )
            }

            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createViewModel(): SearchViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = SearchViewModel(
                trackDao = trackDao,
                playlistDao = playlistDao,
                userPreferencesRepository = preferencesRepository,
                playbackController = playbackController,
                ioDispatcher = testDispatcher,
                defaultDispatcher = testDispatcher,
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)[SearchViewModel::class.java]
    }
}
