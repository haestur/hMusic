package com.haudio.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.database.dao.FolderDao
import com.haudio.core.database.dao.PlaylistArtworkRow
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.PlaylistWithTrackCount
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.TrackEntity
import com.haudio.core.database.entity.WatchedFolderEntity
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.LibraryScanState
import com.haudio.core.model.ShortTrackFilter
import com.haudio.core.model.TrackSortOrder
import com.haudio.core.model.UserPreferences
import com.haudio.core.source.api.LocalLibraryScanner
import com.haudio.core.source.api.UserPreferencesRepository
import io.mockk.coEvery
import io.mockk.coVerify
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
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val viewModelStore = ViewModelStore()
    private val trackDao: TrackDao = mockk(relaxed = true)
    private val playlistDao: PlaylistDao = mockk(relaxed = true)
    private val folderDao: FolderDao = mockk(relaxed = true)
    private val localLibraryScanner: LocalLibraryScanner = mockk(relaxed = true)
    private val userPreferencesRepository: UserPreferencesRepository = mockk(relaxed = true)
    private val playbackController: PlaybackController = mockk(relaxed = true)

    private val allTracks = listOf(
        TrackEntity(
            id = "1",
            uri = "content://1",
            filePath = "/Music/Jazz/Blue.flac",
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
            filePath = "/Music/Rock/Echoes.mp3",
            title = "Echoes",
            artist = "Pink Floyd",
            album = "Meddle",
            albumArtist = "Pink Floyd",
            durationMs = 1_410_000L,
            trackNumber = 6,
            discNumber = 1,
            year = 1971,
            genre = "Progressive Rock",
            bitrateKbps = 320,
            sampleRateHz = 44_100,
            bitDepth = 16,
            format = "MP3",
            sizeBytes = 56_000_000L,
            dateAddedEpochSec = 200L,
            albumArtUri = null,
            sourceId = AudioTrack.LOCAL_SOURCE_ID,
        ),
        TrackEntity(
            id = "3",
            uri = "content://3",
            filePath = "/Music/FX/Ding.wav",
            title = "Short Ding",
            artist = "FX",
            album = "Samples",
            albumArtist = "FX",
            durationMs = 8_000L,
            trackNumber = 1,
            discNumber = 1,
            year = 2022,
            genre = "FX",
            bitrateKbps = 1411,
            sampleRateHz = 44_100,
            bitDepth = 16,
            format = "WAV",
            sizeBytes = 1_400_000L,
            dateAddedEpochSec = 50L,
            albumArtUri = null,
            sourceId = AudioTrack.LOCAL_SOURCE_ID,
        ),
    )

    private val scanStateFlow = MutableStateFlow<LibraryScanState>(LibraryScanState.Idle)
    private val playlistsFlow = MutableStateFlow<List<PlaylistWithTrackCount>>(emptyList())
    private val artworksFlow = MutableStateFlow<List<PlaylistArtworkRow>>(emptyList())
    private val foldersFlow = MutableStateFlow<List<WatchedFolderEntity>>(emptyList())
    private val preferencesFlow = MutableStateFlow(UserPreferences())

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { localLibraryScanner.scanState } returns scanStateFlow
        every { playlistDao.observePlaylistsWithCount() } returns playlistsFlow
        every { playlistDao.observePlaylistArtworks() } returns artworksFlow
        every { folderDao.observeAll() } returns foldersFlow
        every { userPreferencesRepository.preferences } returns preferencesFlow
        coEvery { folderDao.getAllOnce() } returns emptyList()
        coEvery { localLibraryScanner.scan(any()) } returns LibraryScanState.Completed(3, 0)
        every { trackDao.observeTracks(any(), any(), any()) } answers {
            val query = firstArg<String>()
            val sortOrder = secondArg<String>()
            val minDurationMs = thirdArg<Long>()
            val filtered = allTracks.filter {
                it.durationMs >= minDurationMs &&
                    (
                        query.isBlank() ||
                            it.title.contains(query, ignoreCase = true) ||
                            it.artist.contains(query, ignoreCase = true) ||
                            it.album.contains(query, ignoreCase = true)
                        )
            }
            val sorted = when (sortOrder) {
                TrackSortOrder.ARTIST.name -> filtered.sortedBy { it.artist }
                TrackSortOrder.ALBUM.name -> filtered.sortedBy { it.album }
                TrackSortOrder.DATE_ADDED.name -> filtered.sortedByDescending { it.dateAddedEpochSec }
                else -> filtered.sortedBy { it.title }
            }
            flowOf(sorted)
        }
    }

    @AfterEach
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `emits loaded tracks albums artists and filters by search query`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            val initial = awaitItem()
            val loaded = if (initial.isLoading) awaitItem() else initial

            assertFalse(loaded.isLoading)
            assertEquals(3, loaded.tracks.size)
            assertEquals(3, loaded.albums.size)
            assertEquals(3, loaded.artists.size)

            viewModel.onIntent(LibraryUiIntent.UpdateSearchQuery("Miles"))

            var filteredState = awaitItem()
            while (filteredState.tracks.size != 1) {
                filteredState = awaitItem()
            }
            assertEquals("Miles", filteredState.searchQuery)
            assertEquals("Blue in Green", filteredState.tracks.single().title)
            assertEquals(1, filteredState.albums.size)
            assertEquals(1, filteredState.artists.size)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `applies short track filter and playlist grid columns from preferences`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            val initial = awaitItem()
            val loaded = if (initial.isLoading) awaitItem() else initial
            assertEquals(3, loaded.tracks.size)
            assertEquals(2, loaded.playlistGridColumns)

            preferencesFlow.value = UserPreferences(
                shortTrackFilter = ShortTrackFilter.UNDER_30_SEC,
                playlistGridColumns = 3,
            )

            var updated = awaitItem()
            while (updated.tracks.size != 2 || updated.playlistGridColumns != 3) {
                updated = awaitItem()
            }

            assertEquals(2, updated.tracks.size)
            assertFalse(updated.tracks.any { it.id == "3" })
            assertEquals(3, updated.playlistGridColumns)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `updates sort order switches sub tabs and starts playback queue`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            val initial = awaitItem()
            val loaded = if (initial.isLoading) awaitItem() else initial

            viewModel.onIntent(LibraryUiIntent.UpdateSortOrder(TrackSortOrder.DATE_ADDED))
            var sorted = awaitItem()
            while (sorted.sortOrder != TrackSortOrder.DATE_ADDED || sorted.tracks.firstOrNull()?.title != "Echoes") {
                sorted = awaitItem()
            }
            assertEquals(TrackSortOrder.DATE_ADDED, sorted.sortOrder)
            assertEquals("Echoes", sorted.tracks.first().title)

            viewModel.onIntent(LibraryUiIntent.SelectSubTab(LibrarySubTab.ALBUMS))
            var switched = awaitItem()
            while (switched.subTab != LibrarySubTab.ALBUMS) {
                switched = awaitItem()
            }
            assertEquals(LibrarySubTab.ALBUMS, switched.subTab)

            val trackToPlay = loaded.tracks.first()
            viewModel.onIntent(LibraryUiIntent.PlayTrack(track = trackToPlay, queue = loaded.tracks))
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

    @Test
    fun `scan state transitions and playlist actions invoke dao and scanner`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            val initial = awaitItem()
            if (initial.isLoading) {
                awaitItem()
            }

            scanStateFlow.value = LibraryScanState.Scanning(processedCount = 1, totalCount = 3)
            var scanning = awaitItem()
            while (scanning.scanState !is LibraryScanState.Scanning) {
                scanning = awaitItem()
            }
            assertEquals(1, (scanning.scanState as LibraryScanState.Scanning).processedCount)

            viewModel.onIntent(LibraryUiIntent.CreatePlaylist("Late Night"))
            viewModel.onIntent(LibraryUiIntent.TriggerScan)

            coVerify(exactly = 1) { playlistDao.insertPlaylist(match { it.name == "Late Night" }) }
            coVerify(exactly = 1) { localLibraryScanner.scan(any()) }

            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createViewModel(): LibraryViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = LibraryViewModel(
                trackDao = trackDao,
                playlistDao = playlistDao,
                folderDao = folderDao,
                localLibraryScanner = localLibraryScanner,
                userPreferencesRepository = userPreferencesRepository,
                playbackController = playbackController,
                ioDispatcher = testDispatcher,
                defaultDispatcher = testDispatcher,
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)[LibraryViewModel::class.java]
    }
}
