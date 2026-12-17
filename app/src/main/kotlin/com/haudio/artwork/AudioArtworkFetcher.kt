package com.haudio.artwork

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.mapper.toDomain
import com.haudio.core.model.AudioTrack
import com.haudio.core.tags.TagRepository
import okio.Buffer
import java.io.File
import java.util.Locale

class AudioArtworkFetcher(
    private val context: Context,
    private val uriString: String,
    private val options: Options,
    private val trackDao: TrackDao,
    private val tagRepository: TagRepository,
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val androidUri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null

        // 1. If MediaStore albumart URI, try MediaStore bitmap stream first
        if (uriString.startsWith("content://media/external/audio/albumart/", ignoreCase = true)) {
            val mediaStoreBytes = readContentStreamBytes(androidUri)
            if (mediaStoreBytes != null) {
                return bytesToResult(mediaStoreBytes, DataSource.DISK)
            }
            val linkedTrack = trackDao.getTrackByAlbumArtUri(uriString)?.toDomain()
            if (linkedTrack != null) {
                val resolved = extractTrackOrFolderArtwork(linkedTrack)
                if (resolved != null) {
                    return bytesToResult(resolved, DataSource.DISK)
                }
            }
            return null
        }

        // 2. Track URI (SAF or MediaStore /audio/media/... where MediaStore had no albumId)
        val matchedTrack = trackDao.getTrackByUri(uriString)?.toDomain()
        if (matchedTrack != null) {
            val resolved = extractTrackOrFolderArtwork(matchedTrack)
            if (resolved != null) {
                return bytesToResult(resolved, DataSource.DISK)
            }
            return null
        }

        // 3. Direct embedded extraction from audio URI
        val directEmbedded = extractEmbeddedArtwork(androidUri)
        if (directEmbedded != null) {
            return bytesToResult(directEmbedded, DataSource.DISK)
        }
        return null
    }

    private suspend fun extractTrackOrFolderArtwork(track: AudioTrack): ByteArray? {
        val trackUri = runCatching { Uri.parse(track.uri) }.getOrNull()
        if (trackUri != null) {
            extractEmbeddedArtwork(trackUri)?.let { return it }
        }
        val tagLibArt = runCatching { tagRepository.readTags(track).artworkBytes }.getOrNull()
        if (tagLibArt != null && tagLibArt.isNotEmpty()) {
            return tagLibArt
        }
        return readFolderCoverBytes(track.filePath)
    }

    private fun extractEmbeddedArtwork(uri: Uri): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.embeddedPicture?.takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun readFolderCoverBytes(filePath: String): ByteArray? {
        if (filePath.isBlank() || filePath.startsWith("content://")) return null
        val parentDir = File(filePath).parentFile ?: return null
        val coverFile = runCatching {
            parentDir.listFiles()?.firstOrNull { file ->
                file.isFile && file.name.lowercase(Locale.ROOT) in FOLDER_COVER_NAMES
            }
        }.getOrNull() ?: return null
        return runCatching { coverFile.readBytes().takeIf { it.isNotEmpty() } }.getOrNull()
    }

    private fun readContentStreamBytes(uri: Uri): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            input.readBytes().takeIf { it.isNotEmpty() }
        }
    }.getOrNull()

    private fun bytesToResult(bytes: ByteArray, dataSource: DataSource): FetchResult {
        val buffer = Buffer().write(bytes)
        return SourceFetchResult(
            source = ImageSource(source = buffer, fileSystem = options.fileSystem),
            mimeType = null,
            dataSource = dataSource,
        )
    }

    class Factory(
        private val context: Context,
        private val trackDao: TrackDao,
        private val tagRepository: TagRepository,
    ) : Fetcher.Factory<coil3.Uri> {

        override fun create(
            data: coil3.Uri,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher? {
            val raw = data.toString()
            val isMediaStoreAlbumArt = raw.startsWith("content://media/external/audio/albumart/", ignoreCase = true)
            val isMediaStoreAudio = raw.startsWith("content://media/external/audio/media/", ignoreCase = true)
            val hasAudioExt = AUDIO_EXTENSIONS.any { ext ->
                raw.substringAfterLast('.', "").substringBefore('?').equals(ext, ignoreCase = true)
            }
            val isSafAudioDoc = raw.startsWith("content://", ignoreCase = true) && hasAudioExt
            return if (isMediaStoreAlbumArt || isMediaStoreAudio || isSafAudioDoc) {
                AudioArtworkFetcher(
                    context = context,
                    uriString = raw,
                    options = options,
                    trackDao = trackDao,
                    tagRepository = tagRepository,
                )
            } else {
                null
            }
        }
    }

    private companion object {
        private val FOLDER_COVER_NAMES = setOf(
            "cover.jpg",
            "cover.jpeg",
            "cover.png",
            "folder.jpg",
            "folder.jpeg",
            "folder.png",
            "front.jpg",
            "front.jpeg",
            "front.png",
        )
        private val AUDIO_EXTENSIONS = setOf(
            "flac", "wav", "mp3", "m4a", "mp4", "aac", "alac", "ogg", "oga",
            "opus", "wv", "ape", "aiff", "aif", "dsf", "dff", "mka", "wma",
        )
    }
}
