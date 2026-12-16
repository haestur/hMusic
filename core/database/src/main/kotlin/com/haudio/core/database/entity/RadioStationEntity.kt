package com.haudio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "radio_stations")
public data class RadioStationEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    public val id: Long = 0L,
    @ColumnInfo(name = "name")
    public val name: String,
    @ColumnInfo(name = "stream_url")
    public val streamUrl: String,
    @ColumnInfo(name = "genre")
    public val genre: String = "",
    @ColumnInfo(name = "bitrate_kbps")
    public val bitrateKbps: Int = 0,
    @ColumnInfo(name = "artwork_url")
    public val artworkUrl: String = "",
    @ColumnInfo(name = "added_at_epoch_sec")
    public val addedAtEpochSec: Long = 0L,
)
