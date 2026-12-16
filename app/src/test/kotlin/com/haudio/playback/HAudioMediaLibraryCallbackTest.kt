package com.haudio.playback

import android.net.Uri
import android.os.SystemClock
import android.text.TextUtils
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.PlaylistWithTrackCount
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.TrackEntity
import com.haudio.core.model.Album
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.UserPreferences
import com.haudio.core.source.api.UserPreferencesRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalCoroutinesApi::class)
class HAudioMediaLibraryCallbackTest {

    private val trackDao: TrackDao = mockk(relaxed = true)
    private val playlistDao: PlaylistDao = mockk(relaxed = true)
    private val preferencesRepository: UserPreferencesRepository = mockk(relaxed = true)
    private val session: MediaLibrarySession = mockk(relaxed = true)
    private val controllerInfo: MediaSession.ControllerInfo = mockk(relaxed = true)

    private val fakeUriParser: (String) -> Uri = { raw ->
        mockk<Uri> {
            every { this@mockk.toString() } returns raw
        }
    }

    @BeforeEach
    fun setUp() {
        mockkStatic(SystemClock::class)
        mockkStatic(TextUtils::class)
        every { SystemClock.elapsedRealtime() } returns 1_000L
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(TextUtils::class)
        unmockkStatic(SystemClock::class)
    }

    private val sampleTrack1 = TrackEntity(
        id = "1",
        uri = "content://media/external/audio/media/1",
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
        sampleRateHz = 96_000,
        bitDepth = 24,
        format = "FLAC",
        sizeBytes = 50_000_000L,
        dateAddedEpochSec = 100L,
        albumArtUri = "content://media/external/audio/albumart/10",
        sourceId = AudioTrack.LOCAL_SOURCE_ID,
    )

    private val sampleTrack2 = TrackEntity(
        id = "2",
        uri = "content://media/external/audio/media/2",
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
        bitrateKbps = 1411,
        sampleRateHz = 96_000,
        bitDepth = 24,
        format = "FLAC",
        sizeBytes = 35_000_000L,
        dateAddedEpochSec = 101L,
        albumArtUri = "content://media/external/audio/albumart/10",
        sourceId = AudioTrack.LOCAL_SOURCE_ID,
    )

    @Test
    fun `builds root top categories albums playlists and playable track items`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        every { preferencesRepository.preferences } returns MutableStateFlow(UserPreferences())
        coEvery { trackDao.getAllTracksOnce(any()) } returns listOf(sampleTrack2, sampleTrack1)
        coEvery { playlistDao.getPlaylistsWithCountOnce() } returns listOf(
            PlaylistWithTrackCount(
                id = 5L,
                name = "Driving Mix",
                createdAtEpochSec = 10L,
                updatedAtEpochSec = 20L,
                trackCount = 1,
                totalDurationMs = 320_000L,
            ),
        )
        coEvery { playlistDao.getTracksForPlaylistOnce(5L) } returns listOf(sampleTrack1)

        val callback = HAudioMediaLibraryCallback(
            trackDao = trackDao,
            playlistDao = playlistDao,
            preferencesRepository = preferencesRepository,
            scope = this,
            ioDispatcher = dispatcher,
            uriParser = fakeUriParser,
        )

        val rootResult = callback.onGetLibraryRoot(session, controllerInfo, null).get()
        assertEquals(LibraryResult.RESULT_SUCCESS, rootResult.resultCode)
        assertEquals(HAudioMediaLibraryCallback.ROOT_ID, rootResult.value?.mediaId)
        assertTrue(rootResult.value?.mediaMetadata?.isBrowsable == true)

        val categoriesResult = callback.onGetChildren(
            session = session,
            browser = controllerInfo,
            parentId = HAudioMediaLibraryCallback.ROOT_ID,
            page = 0,
            pageSize = 10,
            params = null,
        ).get()
        val categories = categoriesResult.value.orEmpty()
        assertEquals(listOf("Все треки", "Альбомы", "Плейлисты"), categories.map { it.mediaMetadata.title.toString() })
        assertTrue(categories.all { it.mediaMetadata.isBrowsable == true && it.mediaMetadata.isPlayable == false })

        val albumsResult = callback.onGetChildren(
            session = session,
            browser = controllerInfo,
            parentId = HAudioMediaLibraryCallback.CATEGORY_ALBUMS,
            page = 0,
            pageSize = 10,
            params = null,
        ).get()
        val albumItem = albumsResult.value.orEmpty().single()
        val expectedAlbumId = Album.createId("Discovery", "Daft Punk")
        assertEquals("${HAudioMediaLibraryCallback.ALBUM_PREFIX}$expectedAlbumId", albumItem.mediaId)
        assertEquals(MediaMetadata.MEDIA_TYPE_ALBUM, albumItem.mediaMetadata.mediaType)

        val albumTracksResult = callback.onGetChildren(
            session = session,
            browser = controllerInfo,
            parentId = albumItem.mediaId,
            page = 0,
            pageSize = 10,
            params = null,
        ).get()
        val albumTracks = albumTracksResult.value.orEmpty()
        assertEquals(listOf("One More Time", "Aerodynamic"), albumTracks.map { it.mediaMetadata.title.toString() })
        assertTrue(albumTracks.all { it.mediaMetadata.isPlayable == true && it.mediaMetadata.isBrowsable == false })

        val playlistTracksResult = callback.onGetChildren(
            session = session,
            browser = controllerInfo,
            parentId = "${HAudioMediaLibraryCallback.PLAYLIST_PREFIX}5",
            page = 0,
            pageSize = 10,
            params = null,
        ).get()
        assertEquals(1, playlistTracksResult.value.orEmpty().size)
        assertEquals(sampleTrack1.uri, playlistTracksResult.value?.first()?.localConfiguration?.uri?.toString())
    }

    @Test
    fun `resolves mediaId uris on add and set media items and supports search`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        every { preferencesRepository.preferences } returns MutableStateFlow(UserPreferences())
        coEvery { trackDao.getTrackById("1") } returns sampleTrack1
        coEvery { trackDao.searchTracksOnce("One More", any()) } returns listOf(sampleTrack1)

        val callback = HAudioMediaLibraryCallback(
            trackDao = trackDao,
            playlistDao = playlistDao,
            preferencesRepository = preferencesRepository,
            scope = this,
            ioDispatcher = dispatcher,
            uriParser = fakeUriParser,
        )

        val unresolvedItem = MediaItem.Builder()
            .setMediaId("${HAudioMediaLibraryCallback.TRACK_PREFIX}1")
            .build()

        val resolvedList = callback.onAddMediaItems(
            mediaSession = session,
            controller = controllerInfo,
            mediaItems = mutableListOf(unresolvedItem),
        ).get()
        assertEquals(1, resolvedList.size)
        assertNotNull(resolvedList.first().localConfiguration)
        assertEquals(sampleTrack1.uri, resolvedList.first().localConfiguration?.uri?.toString())

        val setItemsResult = callback.onSetMediaItems(
            mediaSession = session,
            controller = controllerInfo,
            mediaItems = mutableListOf(unresolvedItem),
            startIndex = 0,
            startPositionMs = 0L,
        ).get()
        assertEquals(1, setItemsResult.mediaItems.size)
        assertEquals(0, setItemsResult.startIndex)
        assertFalse(setItemsResult.mediaItems.first().mediaMetadata.isBrowsable == true)

        val getItemResult = callback.onGetItem(
            session = session,
            browser = controllerInfo,
            mediaId = "${HAudioMediaLibraryCallback.TRACK_PREFIX}1",
        ).get()
        assertEquals(LibraryResult.RESULT_SUCCESS, getItemResult.resultCode)
        assertEquals(sampleTrack1.uri, getItemResult.value?.localConfiguration?.uri?.toString())

        val searchVoid = callback.onSearch(session, controllerInfo, "One More", null).get()
        assertEquals(LibraryResult.RESULT_SUCCESS, searchVoid.resultCode)
        verify(exactly = 1) { session.notifySearchResultChanged(controllerInfo, "One More", 1, null) }

        val searchItems = callback.onGetSearchResult(session, controllerInfo, "One More", 0, 10, null).get()
        assertEquals(1, searchItems.value.orEmpty().size)
        assertEquals("One More Time", searchItems.value?.first()?.mediaMetadata?.title?.toString())
    }
}
