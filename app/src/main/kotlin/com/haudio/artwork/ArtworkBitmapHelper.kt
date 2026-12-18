package com.haudio.artwork

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.haudio.core.model.AudioTrack
import com.haudio.core.tags.TagRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ArtworkBitmapHelper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tagRepository: TagRepository,
) {
    suspend fun loadNotificationArtworkJpeg(
        track: AudioTrack,
        maxDimensionPx: Int = 512,
    ): ByteArray? = withContext(Dispatchers.IO) {
        val raw = loadRawArtworkBytes(track) ?: return@withContext null
        val decoded = decodeScaledBitmap(raw, maxDimensionPx) ?: return@withContext null
        try {
            ByteArrayOutputStream().use { out ->
                decoded.compress(Bitmap.CompressFormat.JPEG, 85, out)
                out.toByteArray()
            }
        } finally {
            decoded.recycle()
        }
    }

    suspend fun loadWidgetArtworkBitmap(
        track: AudioTrack,
        maxDimensionPx: Int = 384,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val raw = loadRawArtworkBytes(track) ?: return@withContext null
        decodeScaledBitmap(raw, maxDimensionPx)
    }

    private suspend fun loadRawArtworkBytes(track: AudioTrack): ByteArray? {
        val trackUri = runCatching { Uri.parse(track.uri) }.getOrNull()

        // 1. TagLib embedded art (always fresh immediately after tag writes)
        val tagLibArt = runCatching { tagRepository.readTags(track).artworkBytes }.getOrNull()
        if (tagLibArt != null && tagLibArt.isNotEmpty()) {
            return tagLibArt
        }

        // 2. MediaMetadataRetriever embedded picture
        if (trackUri != null) {
            val retriever = MediaMetadataRetriever()
            val mmrArt = try {
                retriever.setDataSource(context, trackUri)
                retriever.embeddedPicture?.takeIf { it.isNotEmpty() }
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
            if (mmrArt != null) return mmrArt
        }

        // 3. Explicit albumArtUri if present (MediaStore or SAF cover file)
        val artUriStr = track.albumArtUri?.takeIf { it.isNotBlank() }
        if (artUriStr != null && artUriStr != track.uri) {
            val artUri = runCatching { Uri.parse(artUriStr) }.getOrNull()
            if (artUri != null) {
                val streamBytes = runCatching {
                    context.contentResolver.openInputStream(artUri)?.use { it.readBytes() }
                }.getOrNull()?.takeIf { it.isNotEmpty() }
                if (streamBytes != null) return streamBytes
            }
        }

        // 4. Local folder cover (cover.jpg / folder.jpg / front.jpg)
        return readLocalFolderCoverBytes(track.filePath)
    }

    private fun readLocalFolderCoverBytes(filePath: String): ByteArray? {
        if (filePath.isBlank() || filePath.startsWith("content://")) return null
        val parentDir = File(filePath).parentFile ?: return null
        val coverFile = runCatching {
            parentDir.listFiles()?.firstOrNull { file ->
                file.isFile && file.name.lowercase(Locale.ROOT) in FOLDER_COVER_NAMES
            }
        }.getOrNull() ?: return null
        return runCatching { coverFile.readBytes().takeIf { it.isNotEmpty() } }.getOrNull()
    }

    private fun decodeScaledBitmap(
        rawBytes: ByteArray,
        maxDimensionPx: Int,
    ): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while ((bounds.outWidth / sampleSize) > maxDimensionPx * 2 ||
            (bounds.outHeight / sampleSize) > maxDimensionPx * 2
        ) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val base = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: return null

        val maxSide = maxOf(base.width, base.height).coerceAtLeast(1)
        if (maxSide <= maxDimensionPx) {
            return base
        }

        val scale = maxDimensionPx.toFloat() / maxSide.toFloat()
        val targetW = (base.width * scale).toInt().coerceAtLeast(1)
        val targetH = (base.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(base, targetW, targetH, true)
        if (scaled !== base) {
            base.recycle()
        }
        scaled
    }.getOrNull()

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
    }
}
