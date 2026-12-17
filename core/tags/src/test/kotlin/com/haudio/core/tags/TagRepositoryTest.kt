package com.haudio.core.tags

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.haudio.core.model.AudioTrack
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

class TagRepositoryTest {

    private lateinit var tempCacheDir: File
    private val context: Context = mockk(relaxed = true)
    private val contentResolver: ContentResolver = mockk(relaxed = true)
    private val tagBridge: TagBridge = mockk(relaxed = true)
    private val mockedUri: Uri = mockk(relaxed = true)

    @BeforeEach
    fun setUp() {
        tempCacheDir = Files.createTempDirectory("haudio_tag_repo_test").toFile()
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockedUri
        every { mockedUri.scheme } returns "content"
        every { context.cacheDir } returns tempCacheDir
        every { context.contentResolver } returns contentResolver
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
        tempCacheDir.deleteRecursively()
    }

    @Test
    fun `resolves staging file extensions accurately including ALAC in M4A`() {
        val base = AudioTrack(
            id = "1",
            uri = "content://media/external/audio/media/1",
            filePath = "/Music/Track.m4a",
            title = "Track",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            format = "ALAC",
        )
        assertEquals("m4a", TagRepository.resolveStagingExtension(base))
        assertEquals("m4a", TagRepository.resolveStagingExtension(base.copy(filePath = "", format = "ALAC")))
        assertEquals("ogg", TagRepository.resolveStagingExtension(base.copy(filePath = "", format = "Vorbis")))
        assertEquals("flac", TagRepository.resolveStagingExtension(base.copy(filePath = "/Music/Song.FLAC", format = "FLAC")))
    }

    @Test
    fun `stages content URI in cacheDir writes with TagLib verifies and streams back`() = runTest {
        val sourceBytes = "FAKE_AUDIO_HEADER_BYTES".toByteArray()
        val outputCapture = ByteArrayOutputStream()
        every { contentResolver.openInputStream(mockedUri) } returns ByteArrayInputStream(sourceBytes)
        every { contentResolver.openOutputStream(mockedUri, "wt") } returns outputCapture

        var capturedStagingPath = ""
        every {
            tagBridge.writeTagsAtomic(
                filePath = any(),
                title = any(),
                artist = any(),
                album = any(),
                albumArtist = any(),
                year = any(),
                genre = any(),
                trackNumber = any(),
                discNumber = any(),
                comment = any(),
                lyrics = any(),
                artworkBytes = any(),
                removeArtwork = any(),
            )
        } answers {
            capturedStagingPath = firstArg()
            true
        }
        every { tagBridge.readTags(any()) } returns arrayOf("Updated", "Artist", "Album")

        val repository = TagRepository(tagBridge = tagBridge, context = context)
        val track = AudioTrack(
            id = "ms_42",
            uri = "content://media/external/audio/media/42",
            filePath = "content://media/external/audio/media/42",
            title = "Original",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            format = "ALAC",
        )
        val meta = AudioTagMetadata(
            title = "Updated",
            artist = "Artist",
            album = "Album",
        )

        val outcome = repository.writeTagsDetailed(track, meta)
        assertTrue(outcome is TagWriteOutcome.Success)
        assertTrue(capturedStagingPath.endsWith(".m4a"))
        assertTrue(!File(capturedStagingPath).exists())
        assertArrayEquals(sourceBytes, outputCapture.toByteArray())
        verify(exactly = 1) { tagBridge.readTags(capturedStagingPath) }
    }
}
