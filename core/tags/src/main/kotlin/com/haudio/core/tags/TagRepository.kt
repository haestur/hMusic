package com.haudio.core.tags

import android.app.RecoverableSecurityException
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.MediaStore
import com.haudio.core.model.AudioTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

public sealed interface TagWriteOutcome {
    public data object Success : TagWriteOutcome
    public data class Failure(public val reason: String) : TagWriteOutcome
    public data class NeedsPermission(public val intentSender: IntentSender) : TagWriteOutcome
}

@Singleton
public class TagRepository internal constructor(
    private val tagBridge: TagBridge,
    private val context: Context,
) {
    @Inject
    public constructor(
        nativeTagBridge: NativeTagBridge,
        @ApplicationContext context: Context,
    ) : this(tagBridge = nativeTagBridge as TagBridge, context = context)

    public fun backendInfo(): String = runCatching {
        tagBridge.getBackendInfo()
    }.getOrDefault("TagLib 1.13.1")

    public fun canEditTrack(track: AudioTrack): Boolean =
        tagBridge.hasTagSupport(track.filePath.ifBlank { track.uri })

    public fun createBatchWritePermissionRequest(tracks: List<AudioTrack>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val mediaUris = tracks.mapNotNull { track ->
            val parsed = runCatching { Uri.parse(track.uri) }.getOrNull() ?: return@mapNotNull null
            if (!track.uri.startsWith("content://media/", ignoreCase = true)) {
                return@mapNotNull null
            }
            val alreadyGranted = context.checkUriPermission(
                parsed,
                Process.myPid(),
                Process.myUid(),
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            ) == PackageManager.PERMISSION_GRANTED
            parsed.takeIf { !alreadyGranted }
        }
        if (mediaUris.isEmpty()) return null
        return runCatching {
            MediaStore.createWriteRequest(context.contentResolver, mediaUris).intentSender
        }.getOrNull()
    }

    public suspend fun readTags(track: AudioTrack): AudioTagMetadata = withContext(Dispatchers.IO) {
        val localFile = resolveReadableFile(track)
        if (localFile != null && localFile.exists()) {
            try {
                val arr = tagBridge.readTags(localFile.absolutePath)
                val art = tagBridge.readArtwork(localFile.absolutePath)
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
    ): Boolean = writeTagsDetailed(track, metadata) is TagWriteOutcome.Success

    public suspend fun writeTagsDetailed(
        track: AudioTrack,
        metadata: AudioTagMetadata,
    ): TagWriteOutcome = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(track.uri) }.getOrNull()
        val ext = resolveStagingExtension(track)

        if (uri != null && uri.scheme.equals("content", ignoreCase = true)) {
            val stagingFile = copyTrackToStagingFile(uri, track, ext)
                ?: return@withContext TagWriteOutcome.Failure(
                    "Не удалось прочитать исходный аудиофайл (${track.title})",
                )
            try {
                val wrote = tagBridge.writeTagsAtomic(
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
                    val nativeReason = tagBridge.getLastError().trim()
                    val detail = nativeReason.ifBlank { "не удалось записать теги в формат .$ext" }
                    return@withContext TagWriteOutcome.Failure("TagLib ($detail)")
                }

                val verifyRead = runCatching {
                    tagBridge.readTags(stagingFile.absolutePath)
                }.getOrNull()
                if (verifyRead == null || verifyRead.isEmpty()) {
                    return@withContext TagWriteOutcome.Failure(
                        "Ошибка верификации файла .$ext после записи тегов",
                    )
                }

                val outcome = writeStagingFileBackToUri(uri, stagingFile)
                if (outcome is TagWriteOutcome.Success) {
                    scanUpdatedFilePathIfLocal(track.filePath)
                }
                return@withContext outcome
            } finally {
                stagingFile.delete()
            }
        }

        val directFile = track.filePath
            .takeIf { it.isNotBlank() && !it.startsWith("content://") }
            ?.let(::File)
            ?.takeIf { it.exists() && it.canWrite() }
            ?: return@withContext TagWriteOutcome.Failure(
                "Файл недоступен для прямой записи: ${track.filePath.ifBlank { track.uri }}",
            )

        val wrote = tagBridge.writeTagsAtomic(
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
        if (wrote) {
            scanUpdatedFilePathIfLocal(directFile.absolutePath)
            TagWriteOutcome.Success
        } else {
            val detail = tagBridge.getLastError().trim().ifBlank { "не удалось обновить файл ${directFile.name}" }
            TagWriteOutcome.Failure("TagLib ($detail)")
        }
    }

    private fun writeStagingFileBackToUri(
        uri: Uri,
        stagingFile: File,
    ): TagWriteOutcome {
        return try {
            val stream = runCatching {
                context.contentResolver.openOutputStream(uri, "wt")
            }.getOrNull()
            if (stream != null) {
                stream.use { out ->
                    stagingFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                    out.flush()
                }
                TagWriteOutcome.Success
            } else {
                val pfd = context.contentResolver.openFileDescriptor(uri, "rwt")
                    ?: return TagWriteOutcome.Failure(
                        "Система не предоставила поток записи для URI ($uri)",
                    )
                pfd.use { descriptor ->
                    FileOutputStream(descriptor.fileDescriptor).use { fos ->
                        fos.channel.truncate(0L)
                        fos.channel.position(0L)
                        stagingFile.inputStream().use { input ->
                            input.copyTo(fos)
                        }
                        fos.fd.sync()
                    }
                }
                TagWriteOutcome.Success
            }
        } catch (sec: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                uri.toString().startsWith("content://media/", ignoreCase = true)
            ) {
                val sender = runCatching {
                    MediaStore.createWriteRequest(context.contentResolver, listOf(uri)).intentSender
                }.getOrNull()
                if (sender != null) {
                    return TagWriteOutcome.NeedsPermission(sender)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                return TagWriteOutcome.NeedsPermission(sec.userAction.actionIntent.intentSender)
            }
            TagWriteOutcome.Failure(
                "Доступ к записи отклонен: ${sec.localizedMessage ?: "требуется разрешение на изменение файла"}",
            )
        } catch (err: Throwable) {
            TagWriteOutcome.Failure(
                "Ошибка перезаписи файла: ${err.localizedMessage ?: err::class.simpleName ?: "неизвестная ошибка"}",
            )
        }
    }

    private fun scanUpdatedFilePathIfLocal(filePath: String) {
        if (filePath.isNotBlank() && !filePath.startsWith("content://")) {
            runCatching {
                MediaScannerConnection.scanFile(context, arrayOf(filePath), null, null)
            }
        }
    }

    private fun resolveReadableFile(track: AudioTrack): File? {
        val direct = track.filePath
            .takeIf { it.isNotBlank() && !it.startsWith("content://") }
            ?.let(::File)
            ?.takeIf { it.exists() && it.canRead() }
        if (direct != null) return direct
        val uri = runCatching { Uri.parse(track.uri) }.getOrNull() ?: return null
        return copyTrackToStagingFile(uri, track, resolveStagingExtension(track))
    }

    private fun copyTrackToStagingFile(
        uri: Uri,
        track: AudioTrack,
        ext: String,
    ): File? = runCatching {
        val dir = File(context.cacheDir, STAGING_DIR_NAME).apply { mkdirs() }
        val file = File(dir, "tag_${UUID.randomUUID()}.$ext")
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: track.filePath
                .takeIf { it.isNotBlank() && !it.startsWith("content://") }
                ?.let(::File)
                ?.takeIf { it.exists() && it.canRead() }
                ?.inputStream()
            ?: return null

        inputStream.use { input ->
            file.outputStream().use { output ->
                input.copyTo(output, bufferSize = 32 * 1024)
                output.flush()
            }
        }
        file.setReadable(true, true)
        file.setWritable(true, true)
        file.takeIf { it.exists() && it.length() > 0L }?.let { written ->
            adjustExtensionFromMagicHeader(written)
        }
    }.getOrNull()

    private fun adjustExtensionFromMagicHeader(file: File): File {
        val detectedExt = detectExtensionFromMagicBytes(file) ?: return file
        if (file.extension.equals(detectedExt, ignoreCase = true)) return file
        val renamed = File(file.parentFile, "${file.nameWithoutExtension}.$detectedExt")
        return if (file.renameTo(renamed)) {
            renamed.apply {
                setReadable(true, true)
                setWritable(true, true)
            }
        } else {
            file
        }
    }

    private fun detectExtensionFromMagicBytes(file: File): String? {
        val header = ByteArray(12)
        val read = runCatching {
            file.inputStream().use { it.read(header) }
        }.getOrDefault(0)
        if (read < 4) return null
        val fourCC = String(header, 0, 4, Charsets.US_ASCII)
        return when {
            fourCC == "fLaC" -> "flac"
            fourCC == "OggS" -> null // keep ogg or opus as named
            fourCC == "RIFF" -> "wav"
            fourCC == "FORM" -> "aiff"
            fourCC == "MAC " -> "ape"
            fourCC == "wvpk" -> "wv"
            read >= 8 && String(header, 4, 4, Charsets.US_ASCII) == "ftyp" -> "m4a"
            header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte() -> "mp3"
            (header[0].toInt() and 0xFF) == 0xFF &&
                (header[1].toInt() and 0xE0) == 0xE0 &&
                !file.extension.equals("aac", ignoreCase = true) -> "mp3"
            else -> null
        }
    }

    public companion object {
        private const val STAGING_DIR_NAME = "tag_staging"
        private val KNOWN_EXTENSIONS = setOf(
            "flac",
            "mp3",
            "m4a",
            "mp4",
            "aac",
            "ogg",
            "oga",
            "opus",
            "wav",
            "aiff",
            "aif",
            "wv",
            "ape",
            "wma",
        )

        public fun resolveStagingExtension(track: AudioTrack): String {
            val fromPath = track.filePath
                .substringAfterLast('.', missingDelimiterValue = "")
                .substringBefore('?')
                .lowercase(Locale.ROOT)
                .trim()
            if (fromPath in KNOWN_EXTENSIONS) return fromPath

            return when (track.format.lowercase(Locale.ROOT).trim()) {
                "alac", "m4a", "mp4" -> "m4a"
                "vorbis", "ogg" -> "ogg"
                "aiff", "aif" -> "aiff"
                "wavpack", "wv" -> "wv"
                else -> track.format
                    .lowercase(Locale.ROOT)
                    .filter(Char::isLetterOrDigit)
                    .ifBlank { "mp3" }
            }
        }
    }
}
