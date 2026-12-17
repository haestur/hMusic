package com.haudio.feature.library.scanner

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.haudio.core.audioengine.CueSheetParser
import com.haudio.core.model.AudioTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class AndroidMediaSourceReader @Inject constructor(
    @ApplicationContext private val context: Context,
) : MediaSourceReader {

    override suspend fun readMediaStoreTracks(): List<AudioTrack> = withContext(Dispatchers.IO) {
        if (!hasAudioReadPermission()) {
            return@withContext emptyList()
        }

        val tracks = mutableListOf<AudioTrack>()
        val projection = buildMediaStoreProjection()
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            null,
            sortOrder,
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val displayNameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val trackCol = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
            val yearCol = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
            val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val dateAddedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
            val mimeTypeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
            @Suppress("DEPRECATION")
            val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            val albumArtistCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
            } else {
                -1
            }
            val bitrateCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.BITRATE)
            } else {
                -1
            }
            val genreCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
            } else {
                -1
            }

            while (cursor.moveToNext()) {
                val mediaId = cursor.getLong(idCol)
                val contentUri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    mediaId,
                )
                val displayName = cursor.getStringOrEmpty(displayNameCol)
                val mimeType = cursor.getStringOrNull(mimeTypeCol)
                val filePath = cursor.getStringOrEmpty(dataCol)
                val fileNameForFormat = filePath.ifBlank { displayName }

                if (!AudioFormatMetadataParser.isSupportedAudioFile(fileNameForFormat, mimeType)) {
                    continue
                }

                val initialFormat = AudioFormatMetadataParser.normalizeFormat(fileNameForFormat, mimeType)
                val headerInfo = extractHeaderInfo(contentUri, initialFormat)
                val format = headerInfo.detectedFormat ?: initialFormat
                val rawTitle = cursor.getStringOrEmpty(titleCol)
                val fallbackTitle = displayName.substringBeforeLast('.').ifBlank { "Track $mediaId" }
                val rawTrackNum = cursor.getIntOrZero(trackCol)
                val albumId = cursor.getLongOrZero(albumIdCol)
                val albumArtUri = if (albumId > 0L) {
                    ContentUris.withAppendedId(ALBUM_ART_URI, albumId).toString()
                } else {
                    findLocalFolderCoverUri(filePath) ?: contentUri.toString()
                }

                val rawBitrateBps = cursor.getIntOrZero(bitrateCol)
                val mediaStoreBitrateKbps = if (rawBitrateBps > 0) rawBitrateBps / 1000 else 0
                val headerInfoSnapshot = headerInfo
                val technical = extractTechnicalInfo(contentUri)

                val durationMs = cursor.getLongOrZero(durationCol)
                    .takeIf { it > 0L }
                    ?: technical.durationMs

                val bitrateKbps = mediaStoreBitrateKbps
                    .takeIf { it > 0 }
                    ?: technical.bitrateKbps

                val sampleRateHz = headerInfoSnapshot.sampleRateHz
                    .takeIf { it > 0 }
                    ?: technical.sampleRateHz

                val bitDepth = headerInfoSnapshot.bitDepth
                    .takeIf { it > 0 }
                    ?: technical.bitDepth

                tracks += AudioTrack(
                    id = "ms_$mediaId",
                    uri = contentUri.toString(),
                    filePath = filePath.ifBlank { contentUri.toString() },
                    title = rawTitle.ifBlank { fallbackTitle },
                    artist = cursor.getStringOrEmpty(artistCol).ifBlank { UNKNOWN_ARTIST },
                    album = cursor.getStringOrEmpty(albumCol).ifBlank { UNKNOWN_ALBUM },
                    albumArtist = cursor.getStringOrEmpty(albumArtistCol),
                    durationMs = durationMs,
                    trackNumber = AudioFormatMetadataParser.parseTrackNumber(rawTrackNum.toString()),
                    discNumber = AudioFormatMetadataParser.parseDiscNumber(
                        rawDisc = technical.discNumber,
                        rawMediaStoreTrack = rawTrackNum,
                    ),
                    year = cursor.getIntOrZero(yearCol).takeIf { it > 0 } ?: technical.year,
                    genre = cursor.getStringOrEmpty(genreCol).ifBlank { technical.genre },
                    bitrateKbps = bitrateKbps,
                    sampleRateHz = sampleRateHz,
                    bitDepth = bitDepth,
                    format = format,
                    sizeBytes = cursor.getLongOrZero(sizeCol),
                    dateAddedEpochSec = cursor.getLongOrZero(dateAddedCol),
                    albumArtUri = albumArtUri,
                    sourceId = AudioTrack.LOCAL_SOURCE_ID,
                )
            }
        }

        tracks
    }

    override suspend fun readSafTreeTracks(treeUri: String): List<AudioTrack> = withContext(Dispatchers.IO) {
        val parsedTreeUri = runCatching { Uri.parse(treeUri) }.getOrNull() ?: return@withContext emptyList()
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(parsedTreeUri) }
            .getOrNull()
            ?: return@withContext emptyList()

        val tracks = mutableListOf<AudioTrack>()
        val pendingDirs = ArrayDeque<String>()
        pendingDirs.add(rootDocId)

        while (pendingDirs.isNotEmpty()) {
            val dirId = pendingDirs.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(parsedTreeUri, dirId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )

            val dirAudioTracks = mutableListOf<Pair<String, AudioTrack>>()
            val dirCueUris = mutableListOf<Uri>()
            var dirCoverUri: Uri? = null

            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val docIdCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modifiedCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        val docId = cursor.getString(docIdCol)
                        val displayName = cursor.getStringOrEmpty(nameCol)
                        val mimeType = cursor.getStringOrNull(mimeCol)

                        if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                            pendingDirs.addLast(docId)
                            continue
                        }

                        val docUri = DocumentsContract.buildDocumentUriUsingTree(parsedTreeUri, docId)
                        if (displayName.endsWith(".cue", ignoreCase = true)) {
                            dirCueUris += docUri
                            continue
                        }

                        if (dirCoverUri == null && isFolderCoverFileName(displayName)) {
                            dirCoverUri = docUri
                            continue
                        }

                        if (!AudioFormatMetadataParser.isSupportedAudioFile(displayName, mimeType)) {
                            continue
                        }

                        val built = buildSafTrack(
                            docUri = docUri,
                            docId = docId,
                            displayName = displayName,
                            mimeType = mimeType,
                            sizeBytes = cursor.getLongOrZero(sizeCol),
                            lastModifiedMs = cursor.getLongOrZero(modifiedCol),
                        )
                        dirAudioTracks += displayName to built
                    }
                }
            }

            val resolvedDirCover = dirCoverUri?.toString()
            val finalizedDirTracks = if (resolvedDirCover != null) {
                dirAudioTracks.map { (name, track) ->
                    name to track.copy(albumArtUri = resolvedDirCover)
                }
            } else {
                dirAudioTracks
            }

            if (dirCueUris.isEmpty()) {
                tracks += finalizedDirTracks.map { it.second }
            } else {
                val expandedTrackIds = mutableSetOf<String>()
                dirCueUris.forEach { cueUri ->
                    val rawCue = runCatching {
                        context.contentResolver.openInputStream(cueUri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull() ?: return@forEach
                    val cueSheet = CueSheetParser.parse(rawCue)
                    val referencedFile = cueSheet.tracks.firstOrNull()?.fileName.orEmpty()
                    val matchedBase = finalizedDirTracks.firstOrNull { (name, _) ->
                        referencedFile.isNotBlank() && name.equals(referencedFile, ignoreCase = true)
                    }?.second ?: finalizedDirTracks.firstOrNull()?.second
                    if (matchedBase != null && cueSheet.tracks.isNotEmpty()) {
                        expandedTrackIds += matchedBase.id
                        tracks += CueSheetParser.expandTrackWithCue(matchedBase, cueSheet)
                    }
                }
                finalizedDirTracks.forEach { (_, t) ->
                    if (t.id !in expandedTrackIds) tracks += t
                }
            }
        }

        tracks
    }

    private fun buildSafTrack(
        docUri: Uri,
        docId: String,
        displayName: String,
        mimeType: String?,
        sizeBytes: Long,
        lastModifiedMs: Long,
    ): AudioTrack {
        val initialFormat = AudioFormatMetadataParser.normalizeFormat(displayName, mimeType)
        val headerInfo = extractHeaderInfo(docUri, initialFormat)
        val format = headerInfo.detectedFormat ?: initialFormat
        val technical = extractTechnicalInfo(docUri)
        val fallbackTitle = displayName.substringBeforeLast('.').ifBlank { displayName }
        val pseudoPath = resolveSafDisplayPath(docId, displayName)

        return AudioTrack(
            id = "saf_${docUri.toString().hashCode().toUInt()}",
            uri = docUri.toString(),
            filePath = pseudoPath,
            title = technical.title.ifBlank { fallbackTitle },
            artist = technical.artist.ifBlank { UNKNOWN_ARTIST },
            album = technical.album.ifBlank { UNKNOWN_ALBUM },
            albumArtist = technical.albumArtist,
            durationMs = technical.durationMs,
            trackNumber = AudioFormatMetadataParser.parseTrackNumber(technical.trackNumber),
            discNumber = AudioFormatMetadataParser.parseDiscNumber(technical.discNumber),
            year = technical.year,
            genre = technical.genre,
            bitrateKbps = technical.bitrateKbps,
            sampleRateHz = headerInfo.sampleRateHz.takeIf { it > 0 } ?: technical.sampleRateHz,
            bitDepth = headerInfo.bitDepth.takeIf { it > 0 } ?: technical.bitDepth,
            format = format,
            sizeBytes = sizeBytes,
            dateAddedEpochSec = lastModifiedMs / 1000L,
            albumArtUri = docUri.toString(),
            sourceId = AudioTrack.LOCAL_SOURCE_ID,
        )
    }

    private fun resolveSafDisplayPath(
        docId: String,
        displayName: String,
    ): String {
        val cleaned = docId.substringAfter(':', docId).trim('/')
        return if (cleaned.endsWith(displayName)) {
            "/$cleaned"
        } else {
            "/$cleaned/$displayName".replace("//", "/")
        }
    }

    private fun extractHeaderInfo(
        uri: Uri,
        format: String,
    ): AudioHeaderInfo = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            AudioFormatMetadataParser.parseHeaderInfo(stream, format)
        } ?: AudioHeaderInfo()
    }.getOrDefault(AudioHeaderInfo())

    private fun extractTechnicalInfo(uri: Uri): ExtractedTechnicalMetadata {
        var title = ""
        var artist = ""
        var album = ""
        var albumArtist = ""
        var genre = ""
        var trackNumber = ""
        var discNumber = ""
        var year = 0
        var durationMs = 0L
        var bitrateKbps = 0
        var sampleRateHz = 0
        var bitDepth = 0

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty()
            albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST).orEmpty()
            genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE).orEmpty()
            trackNumber = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER).orEmpty()
            discNumber = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER).orEmpty()
            year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                ?.take(4)
                ?.toIntOrNull()
                ?: 0
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?: 0L
            bitrateKbps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull()
                ?.div(1000)
                ?: 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                sampleRateHz = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                    ?.toIntOrNull()
                    ?: 0
                bitDepth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)
                    ?.toIntOrNull()
                    ?: 0
            }
        } catch (_: Exception) {
            // Keep graceful defaults if MediaMetadataRetriever fails for a file.
        } finally {
            runCatching { retriever.release() }
        }

        if (sampleRateHz == 0 || bitDepth == 0 || bitrateKbps == 0) {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, uri, null)
                for (i in 0 until extractor.trackCount) {
                    val trackFormat = extractor.getTrackFormat(i)
                    val mime = trackFormat.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (!mime.startsWith("audio/")) continue

                    if (sampleRateHz == 0 && trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRateHz = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (bitrateKbps == 0 && trackFormat.containsKey(MediaFormat.KEY_BIT_RATE)) {
                        bitrateKbps = trackFormat.getInteger(MediaFormat.KEY_BIT_RATE) / 1000
                    }
                    if (bitDepth == 0 && trackFormat.containsKey(KEY_BITS_PER_SAMPLE_COMPAT)) {
                        bitDepth = trackFormat.getInteger(KEY_BITS_PER_SAMPLE_COMPAT)
                    }
                    if (bitDepth == 0 && trackFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        val encoding = trackFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        bitDepth = when {
                            encoding == AudioFormat.ENCODING_PCM_8BIT -> 8
                            encoding == AudioFormat.ENCODING_PCM_16BIT -> 16
                            encoding == AudioFormat.ENCODING_PCM_FLOAT -> 32
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                encoding == AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                encoding == AudioFormat.ENCODING_PCM_32BIT -> 32
                            else -> 0
                        }
                    }
                    break
                }
            } catch (_: Exception) {
                // Keep graceful defaults when MediaExtractor cannot open the stream.
            } finally {
                runCatching { extractor.release() }
            }
        }

        return ExtractedTechnicalMetadata(
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            genre = genre,
            trackNumber = trackNumber,
            discNumber = discNumber,
            year = year,
            durationMs = durationMs,
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRateHz,
            bitDepth = bitDepth,
        )
    }

    private fun hasAudioReadPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun buildMediaStoreProjection(): Array<String> {
        val columns = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.MIME_TYPE,
        )
        @Suppress("DEPRECATION")
        columns += MediaStore.Audio.Media.DATA
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            columns += MediaStore.Audio.Media.ALBUM_ARTIST
            columns += MediaStore.Audio.Media.BITRATE
            columns += MediaStore.Audio.Media.GENRE
        }
        return columns.toTypedArray()
    }

    private data class ExtractedTechnicalMetadata(
        val title: String,
        val artist: String,
        val album: String,
        val albumArtist: String,
        val genre: String,
        val trackNumber: String,
        val discNumber: String,
        val year: Int,
        val durationMs: Long,
        val bitrateKbps: Int,
        val sampleRateHz: Int,
        val bitDepth: Int,
    )

    private fun findLocalFolderCoverUri(filePath: String): String? {
        if (filePath.isBlank() || filePath.startsWith("content://")) return null
        val parentDir = java.io.File(filePath).parentFile ?: return null
        val cover = runCatching {
            parentDir.listFiles()?.firstOrNull { file ->
                file.isFile && isFolderCoverFileName(file.name)
            }
        }.getOrNull() ?: return null
        return Uri.fromFile(cover).toString()
    }

    private fun isFolderCoverFileName(name: String): Boolean {
        val lower = name.lowercase(java.util.Locale.ROOT)
        return lower in FOLDER_COVER_NAMES
    }

    private companion object {
        private const val UNKNOWN_ARTIST = "Unknown Artist"
        private const val UNKNOWN_ALBUM = "Unknown Album"
        private const val KEY_BITS_PER_SAMPLE_COMPAT = "bits-per-sample"
        private val ALBUM_ART_URI: Uri = Uri.parse("content://media/external/audio/albumart")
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
    }
}

private fun android.database.Cursor.getStringOrEmpty(columnIndex: Int): String =
    if (columnIndex >= 0 && !isNull(columnIndex)) getString(columnIndex).orEmpty() else ""

private fun android.database.Cursor.getStringOrNull(columnIndex: Int): String? =
    if (columnIndex >= 0 && !isNull(columnIndex)) getString(columnIndex) else null

private fun android.database.Cursor.getIntOrZero(columnIndex: Int): Int =
    if (columnIndex >= 0 && !isNull(columnIndex)) getInt(columnIndex) else 0

private fun android.database.Cursor.getLongOrZero(columnIndex: Int): Long =
    if (columnIndex >= 0 && !isNull(columnIndex)) getLong(columnIndex) else 0L
