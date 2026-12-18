package com.haudio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["title"]),
        Index(value = ["artist"]),
        Index(value = ["album"]),
        Index(value = ["source_id"]),
    ],
)
public data class TrackEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    public val id: String,
    @ColumnInfo(name = "uri")
    public val uri: String,
    @ColumnInfo(name = "file_path")
    public val filePath: String,
    @ColumnInfo(name = "title")
    public val title: String,
    @ColumnInfo(name = "artist")
    public val artist: String,
    @ColumnInfo(name = "album")
    public val album: String,
    @ColumnInfo(name = "album_artist")
    public val albumArtist: String,
    @ColumnInfo(name = "duration_ms")
    public val durationMs: Long,
    @ColumnInfo(name = "track_number")
    public val trackNumber: Int,
    @ColumnInfo(name = "disc_number")
    public val discNumber: Int,
    @ColumnInfo(name = "year")
    public val year: Int,
    @ColumnInfo(name = "genre")
    public val genre: String,
    @ColumnInfo(name = "bitrate_kbps")
    public val bitrateKbps: Int,
    @ColumnInfo(name = "sample_rate_hz")
    public val sampleRateHz: Int,
    @ColumnInfo(name = "bit_depth")
    public val bitDepth: Int,
    @ColumnInfo(name = "format")
    public val format: String,
    @ColumnInfo(name = "size_bytes")
    public val sizeBytes: Long,
    @ColumnInfo(name = "date_added_epoch_sec")
    public val dateAddedEpochSec: Long,
    @ColumnInfo(name = "album_art_uri")
    public val albumArtUri: String?,
    @ColumnInfo(name = "source_id")
    public val sourceId: String,
    @ColumnInfo(name = "replay_gain_track_db")
    public val replayGainTrackDb: Float? = null,
    @ColumnInfo(name = "replay_gain_album_db")
    public val replayGainAlbumDb: Float? = null,
    @ColumnInfo(name = "replay_gain_peak")
    public val replayGainPeak: Float? = null,
    @ColumnInfo(name = "cue_start_ms")
    public val cueStartMs: Long = 0L,
    @ColumnInfo(name = "cue_end_ms")
    public val cueEndMs: Long = 0L,
    @ColumnInfo(name = "cover_version")
    public val coverVersion: Long = 0L,
)
