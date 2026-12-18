package com.haudio.playback

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.text.TextUtils
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import com.haudio.artwork.ArtworkBitmapHelper
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.TrackEntity
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.PlaybackState
import com.haudio.widget.HAudioWidgetUpdater
import io.mockk.coEvery
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Media3PlaybackControllerRefreshTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val context: Context = mockk(relaxed = true)
    private val trackDao: TrackDao = mockk(relaxed = true)
    private val sessionRepository: DataStorePlaybackSessionRepository = mockk(relaxed = true)
    private val artworkBitmapHelper: ArtworkBitmapHelper = mockk(relaxed = true)
    private val mediaController: MediaController = mockk(relaxed = true)
    private val mockedUri: Uri = mockk(relaxed = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockkStatic(Uri::class)
        mockkStatic(SystemClock::class)
        mockkStatic(TextUtils::class)
        every { Uri.parse(any()) } returns mockedUri
        every { SystemClock.elapsedRealtime() } returns 1_000L
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
        mockkObject(HAudioWidgetUpdater)
        justRun {
            HAudioWidgetUpdater.notifyPlaybackStateChanged(
                context = any(),
                scope = any(),
                track = any(),
                isPlaying = any(),
                artworkBitmapHelper = any(),
                forceCoverRefresh = any(),
            )
        }
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(HAudioWidgetUpdater)
        unmockkStatic(TextUtils::class)
        unmockkStatic(SystemClock::class)
        unmockkStatic(Uri::class)
        Dispatchers.resetMain()
    }

    @Test
    fun `refreshTrackMetadata updates PlaybackState MediaMetadata artworkData and Glance widget`() = runTest(testDispatcher) {
        val oldTrack = AudioTrack(
            id = "mp3_1",
            uri = "content://media/external/audio/media/1",
            filePath = "/Music/track.mp3",
            title = "Old Title",
            artist = "Old Artist",
            album = "Old Album",
            durationMs = 200_000L,
            format = "MP3",
            coverVersion = 0L,
        )
        val updatedEntity = TrackEntity(
            id = "mp3_1",
            uri = "content://media/external/audio/media/1",
            filePath = "/Music/track.mp3",
            title = "New Title ænd",
            artist = "New Artist",
            album = "New Album",
            albumArtist = "New Artist",
            durationMs = 200_000L,
            trackNumber = 1,
            discNumber = 1,
            year = 2025,
            genre = "Rock",
            bitrateKbps = 320,
            sampleRateHz = 44_100,
            bitDepth = 16,
            format = "MP3",
            sizeBytes = 8_000_000L,
            dateAddedEpochSec = 1_700_000_000L,
            albumArtUri = "content://media/external/audio/media/1",
            sourceId = "local",
            coverVersion = 12345L,
        )
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())

        coEvery { trackDao.getTrackById("mp3_1") } returns updatedEntity
        coEvery { artworkBitmapHelper.loadNotificationArtworkJpeg(any(), 512) } returns fakeJpeg
        every { mediaController.mediaItemCount } returns 1

        val controller = Media3PlaybackController(
            context = context,
            trackDao = trackDao,
            sessionRepository = sessionRepository,
            artworkBitmapHelper = artworkBitmapHelper,
            connectOnInit = false,
            ioDispatcher = testDispatcher,
            mainDispatcher = testDispatcher,
        )
        controller.setStateAndControllerForTest(
            playbackState = PlaybackState(
                currentTrack = oldTrack,
                queue = listOf(oldTrack),
                currentIndex = 0,
                isPlaying = true,
            ),
            mediaController = mediaController,
        )

        controller.refreshTrackMetadata("mp3_1")

        val refreshed = controller.state.value.currentTrack
        assertEquals("New Title ænd", refreshed?.title)
        assertEquals("New Artist", refreshed?.artist)
        assertEquals(12345L, refreshed?.coverVersion)

        verify(exactly = 1) {
            mediaController.replaceMediaItem(
                0,
                match<MediaItem> { item ->
                    item.mediaId == "mp3_1" &&
                        item.mediaMetadata.title?.toString() == "New Title ænd" &&
                        item.mediaMetadata.artworkData.contentEquals(fakeJpeg)
                },
            )
        }
        verify(exactly = 1) {
            HAudioWidgetUpdater.notifyPlaybackStateChanged(
                context = context,
                scope = any(),
                track = match { it?.id == "mp3_1" && it.coverVersion == 12345L },
                isPlaying = true,
                artworkBitmapHelper = artworkBitmapHelper,
                forceCoverRefresh = true,
            )
        }
        assertTrue(controller.state.value.queue.first().coverVersion == 12345L)
    }
}
