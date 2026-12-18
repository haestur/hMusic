package com.haudio.core.tags

public interface TagBridge {
    public fun getBackendInfo(): String
    public fun getLastError(): String = ""
    public fun hasTagSupport(filePath: String): Boolean
    public fun readTags(filePath: String): Array<String>
    public fun readArtwork(filePath: String): ByteArray
    public fun writeTagsAtomic(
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
}
