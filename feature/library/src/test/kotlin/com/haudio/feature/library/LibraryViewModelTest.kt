package com.haudio.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.haudio.core.database.dao.FolderDao
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.PlaylistWithTrackCount
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.TrackEntity
import com.haudio.core.database.entity.WatchedFolderEntity
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.LibraryScanState
import com.haudio.core.model.TrackSortOrder
import com.haudio.core.source.api.LocalLibraryScanner
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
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
    )

    private val scanStateFlow = MutableStateFlow<LibraryScanState>(LibraryScanState.Idle)
    private val playlistsFlow = MutableStateFlow<List<PlaylistWithTrackCount>>(emptyList())
    private val foldersFlow = MutableStateFlow<List<WatchedFolderEntity>>(emptyList())

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { localLibraryScanner.scanState } returns scanStateFlow
        every { playlistDao.observePlaylistsWithCount() } returns playlistsFlow
        every { playlistDao.observeTracksForPlaylist(any()) } returns flowOf(emptyList())
        every { folderDao.observeAll() } returns foldersFlow
        coEvery { folderDao.getAllOnce() } returns emptyList()
        coEvery { localLibraryScanner.scan(any()) } returns LibraryScanState.Completed(2, 0)
        every { trackDao.observeTracks(any(), any()) } answers {
            val query = firstArg<String>()
            val sortOrder = secondArg<String>()
            val filtered = allTracks.filter {
                query.isBlank() ||
                    it.title.contains(query, ignoreCase = true) ||
                    it.artist.contains(query, ignoreCase = true) ||
                    it.album.contains(query, ignoreCase = true)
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
            assertEquals(2, loaded.tracks.size)
            assertEquals(2, loaded.albums.size)
            assertEquals(2, loaded.artists.size)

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
    fun `updates sort order and switches sub tabs`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            val initial = awaitItem()
            if (initial.isLoading) {
                awaitItem()
            }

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

            scanStateFlow.value = LibraryScanState.Scanning(processedCount = 1, totalCount = 2)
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
                ioDispatcher = testDispatcher,
                defaultDispatcher = testDispatcher,
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)[LibraryViewModel::class.java]
    }
}
