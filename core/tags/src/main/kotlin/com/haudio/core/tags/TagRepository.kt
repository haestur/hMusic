package com.haudio.core.tags

import android.content.Context
import android.net.Uri
import com.haudio.core.model.AudioTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class TagRepository @Inject constructor(
    private val nativeTagBridge: NativeTagBridge,
    @ApplicationContext private val context: Context,
) {
    public fun backendInfo(): String = runCatching {
        nativeTagBridge.nativeGetBackendInfo()
    }.getOrDefault("TagLib 1.13.1")

    public fun canEditTrack(track: AudioTrack): Boolean =
        nativeTagBridge.nativeHasTagSupport(track.filePath.ifBlank { track.uri })

    public suspend fun readTags(track: AudioTrack): AudioTagMetadata = withContext(Dispatchers.IO) {
        val localFile = resolveReadableFile(track)
        if (localFile != null && localFile.exists()) {
            try {
                val arr = nativeTagBridge.nativeReadTags(localFile.absolutePath)
                val art = nativeTagBridge.nativeReadArtwork(localFile.absolutePath)
                    .takeIf { it.isNotEmpty() }
                return@withContext AudioTagMetadata(
                    title = arr.getOrNull(0)?.takeIf { it.isNotBlank() } ?: track.title,
                    artist = arr.getOrNull(1)?.takeIf { it.isNotBlank() } ?: track.artist,
                    album = arr.getOrNull(2)?.takeIf { it.isNotBlank() } ?: track.album,
                    albumArtist = arr.getOrNull(3).orEmpty().ifBlank { track.albumArtist },
                    year = arr.getOrNull(4)?.toIntOrNull() ?: track.year,
                    genre = arr.getOrNull(5).orEmpty().ifBlank { track.genre },
                    trackNumber = arr.getOrNull(6)?.toIntOrNull() ?: track.trackNumber,
                    discNumber = arr.getOrNull(7)?.toIntOrNull() ?: track.discNumber,
                    comment = arr.getOrNull(8).orEmpty(),
                    lyrics = arr.getOrNull(9).orEmpty(),
                    artworkBytes = art,
                )
            } finally {
                if (localFile.parentFile?.name == STAGING_DIR_NAME) {
                    localFile.delete()
                }
            }
        }
        AudioTagMetadata(
            title = track.title,
            artist = track.artist,
            album = track.album,
            albumArtist = track.albumArtist,
            year = track.year,
            genre = track.genre,
            trackNumber = track.trackNumber,
            discNumber = track.discNumber,
        )
    }

    public suspend fun writeTagsAtomic(
        track: AudioTrack,
        metadata: AudioTagMetadata,
    ): Boolean = withContext(Dispatchers.IO) {
        val directFile = track.filePath
            .takeIf { it.isNotBlank() && !it.startsWith("content://") }
            ?.let(::File)
            ?.takeIf { it.exists() && it.canWrite() }

        if (directFile != null) {
            return@withContext nativeTagBridge.nativeWriteTagsAtomic(
                filePath = directFile.absolutePath,
                title = metadata.title,
                artist = metadata.artist,
                album = metadata.album,
                albumArtist = metadata.albumArtist,
                year = metadata.year,
                genre = metadata.genre,
                trackNumber = metadata.trackNumber,
                discNumber = metadata.discNumber,
                comment = metadata.comment,
                lyrics = metadata.lyrics,
                artworkBytes = metadata.artworkBytes,
                removeArtwork = metadata.removeArtwork,
            )
        }

        // SAF / content:// URI atomic staging flow
        val uri = runCatching { Uri.parse(track.uri) }.getOrNull() ?: return@withContext false
        val stagingFile = copyUriToStagingFile(uri, track) ?: return@withContext false
        try {
            val wrote = nativeTagBridge.nativeWriteTagsAtomic(
                filePath = stagingFile.absolutePath,
                title = metadata.title,
                artist = metadata.artist,
                album = metadata.album,
                albumArtist = metadata.albumArtist,
                year = metadata.year,
                genre = metadata.genre,
                trackNumber = metadata.trackNumber,
                discNumber = metadata.discNumber,
                comment = metadata.comment,
                lyrics = metadata.lyrics,
                artworkBytes = metadata.artworkBytes,
                removeArtwork = metadata.removeArtwork,
            )
            if (!wrote || !stagingFile.exists() || stagingFile.length() == 0L) {
                return@withContext false
            }
            val outputStream = runCatching {
                context.contentResolver.openOutputStream(uri, "wt")
            }.getOrNull() ?: return@withContext false

            outputStream.use { out ->
                stagingFile.inputStream().use { input ->
                    input.copyTo(out)
                }
                out.flush()
            }
            true
        } finally {
            stagingFile.delete()
        }
    }

    private fun resolveReadableFile(track: AudioTrack): File? {
        val direct = track.filePath
            .takeIf { it.isNotBlank() && !it.startsWith("content://") }
            ?.let(::File)
            ?.takeIf { it.exists() && it.canRead() }
        if (direct != null) return direct
        val uri = runCatching { Uri.parse(track.uri) }.getOrNull() ?: return null
        return copyUriToStagingFile(uri, track)
    }

    private fun copyUriToStagingFile(
        uri: Uri,
        track: AudioTrack,
    ): File? = runCatching {
        val ext = track.format.lowercase().ifBlank {
            track.filePath.substringAfterLast('.', "mp3").lowercase()
        }
        val dir = File(context.cacheDir, STAGING_DIR_NAME).apply { mkdirs() }
        val file = File(dir, "tag_${UUID.randomUUID()}.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output ->
                input.copyTo(output)
                output.flush()
            }
        } ?: return null
        file.takeIf { it.exists() && it.length() > 0L }
    }.getOrNull()

    private companion object {
        private const val STAGING_DIR_NAME = "tag_staging"
    }
}
