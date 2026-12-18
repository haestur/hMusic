package com.haudio.core.tags

import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class NativeTagBridge @Inject constructor() : TagBridge {

    public fun ensureLoaded() {
        if (loaded.compareAndSet(false, true)) {
            System.loadLibrary("haudio_tags")
        }
    }

    override fun getBackendInfo(): String {
        ensureLoaded()
        return nativeGetBackendInfo()
    }

    override fun getLastError(): String {
        ensureLoaded()
        return nativeGetLastError()
    }

    override fun hasTagSupport(filePath: String): Boolean {
        ensureLoaded()
        return nativeHasTagSupport(filePath)
    }

    override fun readTags(filePath: String): Array<String> {
        ensureLoaded()
        return nativeReadTags(filePath)
    }

    override fun readArtwork(filePath: String): ByteArray {
        ensureLoaded()
        return nativeReadArtwork(filePath)
    }

    override fun writeTagsAtomic(
        filePath: String,
        title: String,
        artist: String,
        album: String,
        albumArtist: String,
        year: Int,
        genre: String,
        trackNumber: Int,
        discNumber: Int,
        comment: String,
        lyrics: String,
        artworkBytes: ByteArray?,
        removeArtwork: Boolean,
    ): Boolean {
        ensureLoaded()
        return nativeWriteTagsAtomic(
            filePath = filePath,
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            year = year,
            genre = genre,
            trackNumber = trackNumber,
            discNumber = discNumber,
            comment = comment,
            lyrics = lyrics,
            artworkBytes = artworkBytes,
            removeArtwork = removeArtwork,
        )
    }

    public external fun nativeGetBackendInfo(): String

    public external fun nativeGetLastError(): String

    public external fun nativeHasTagSupport(filePath: String): Boolean

    public external fun nativeReadTags(filePath: String): Array<String>

    public external fun nativeReadArtwork(filePath: String): ByteArray

    public external fun nativeWriteTagsAtomic(
        filePath: String,
        title: String,
        artist: String,
        album: String,
        albumArtist: String,
        year: Int,
        genre: String,
        trackNumber: Int,
        discNumber: Int,
        comment: String,
        lyrics: String,
        artworkBytes: ByteArray?,
        removeArtwork: Boolean,
    ): Boolean

    private companion object {
        private val loaded = AtomicBoolean(false)
    }
}
