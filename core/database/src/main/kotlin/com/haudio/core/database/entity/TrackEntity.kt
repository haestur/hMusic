package com.haudio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tracks")
public data class TrackEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    public val id: String,
    @ColumnInfo(name = "title")
    public val title: String,
    @ColumnInfo(name = "artist")
    public val artist: String,
    @ColumnInfo(name = "album")
    public val album: String,
    @ColumnInfo(name = "duration_ms")
    public val durationMs: Long,
    @ColumnInfo(name = "sample_rate_hz")
    public val sampleRateHz: Int,
    @ColumnInfo(name = "bit_depth")
    public val bitDepth: Int,
    @ColumnInfo(name = "channels")
    public val channels: Int,
    @ColumnInfo(name = "codec")
    public val codec: String,
    @ColumnInfo(name = "source_uri")
    public val sourceUri: String,
    @ColumnInfo(name = "source_id")
    public val sourceId: String,
)
