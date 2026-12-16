package com.haudio.core.tags

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class NativeTagBridge @Inject constructor() {

    public fun ensureLoaded() {
        System.loadLibrary("haudio_tags")
    }

    public external fun nativeGetBackendInfo(): String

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

    public companion object {
        init {
            System.loadLibrary("haudio_tags")
        }
    }
}
