package com.haudio.core.model

import kotlinx.serialization.Serializable

@Serializable
public data class AudioTrack(
    public val id: String,
    public val uri: String,
    public val filePath: String,
    public val title: String,
    public val artist: String,
    public val album: String,
    public val albumArtist: String = "",
    public val durationMs: Long,
    public val trackNumber: Int = 0,
    public val discNumber: Int = 0,
    public val year: Int = 0,
    public val genre: String = "",
    public val bitrateKbps: Int = 0,
    public val sampleRateHz: Int = 0,
    public val bitDepth: Int = 0,
    public val format: String = "",
    public val sizeBytes: Long = 0L,
    public val dateAddedEpochSec: Long = 0L,
    public val albumArtUri: String? = null,
    public val sourceId: String = LOCAL_SOURCE_ID,
    public val replayGainTrackDb: Float? = null,
    public val replayGainAlbumDb: Float? = null,
    public val replayGainPeak: Float? = null,
    public val cueStartMs: Long = 0L,
    public val cueEndMs: Long = 0L,
    public val coverVersion: Long = 0L,
) {
    public companion object {
        public const val LOCAL_SOURCE_ID: String = "local"
    }
}
