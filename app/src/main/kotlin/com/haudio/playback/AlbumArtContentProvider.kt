package com.haudio.playback

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

class AlbumArtContentProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (!mode.contains("r")) throw FileNotFoundException("Read mode required: $uri")
        val ctx = context ?: throw FileNotFoundException("Context unavailable")
        val targetParam = uri.getQueryParameter(PARAM_SOURCE_URI)
            ?: throw FileNotFoundException("Missing source URI parameter")
        val sourceUri = runCatching { Uri.parse(targetParam) }.getOrNull()
            ?: throw FileNotFoundException("Invalid source URI: $targetParam")

        // Try direct MediaStore/SAF album art stream first
        runCatching {
            ctx.contentResolver.openFileDescriptor(sourceUri, "r")
        }.getOrNull()?.let { return it }

        // Fallback: extract embedded artwork bytes from audio file via MediaMetadataRetriever
        val cacheDir = File(ctx.cacheDir, "auto_artwork").apply { mkdirs() }
        val cacheKey = targetParam.hashCode().toUInt().toString()
        val cachedFile = File(cacheDir, "$cacheKey.jpg")

        if (!cachedFile.exists() || cachedFile.length() == 0L) {
            val retriever = MediaMetadataRetriever()
            val artBytes = try {
                retriever.setDataSource(ctx, sourceUri)
                retriever.embeddedPicture
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }

            if (artBytes != null && artBytes.isNotEmpty()) {
                val tempFile = File(cacheDir, "$cacheKey.tmp")
                tempFile.writeBytes(artBytes)
                tempFile.renameTo(cachedFile)
            }
        }

        if (!cachedFile.exists()) {
            throw FileNotFoundException("Artwork not available for $sourceUri")
        }
        return ParcelFileDescriptor.open(cachedFile, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String = "image/jpeg"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        const val AUTHORITY = "com.haudio.albumart"
        private const val PARAM_SOURCE_URI = "src"

        fun buildArtworkUri(
            albumArtUri: String?,
            trackUri: String?,
        ): Uri? {
            val source = albumArtUri?.takeIf { it.isNotBlank() }
                ?: trackUri?.takeIf { it.isNotBlank() }
                ?: return null
            return Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath("cover")
                .appendQueryParameter(PARAM_SOURCE_URI, source)
                .build()
        }
    }
}
