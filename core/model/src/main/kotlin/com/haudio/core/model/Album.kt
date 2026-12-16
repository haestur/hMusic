package com.haudio.core.model

import kotlinx.serialization.Serializable
import java.util.Base64

@Serializable
public data class Album(
    public val id: String,
    public val title: String,
    public val artist: String,
    public val year: Int = 0,
    public val trackCount: Int,
    public val totalDurationMs: Long = 0L,
    public val albumArtUri: String? = null,
) {
    public companion object {
        public fun createId(
            albumTitle: String,
            albumArtist: String,
        ): String {
            val raw = "$albumTitle\u0000$albumArtist"
            return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(raw.toByteArray(Charsets.UTF_8))
        }
    }
}
