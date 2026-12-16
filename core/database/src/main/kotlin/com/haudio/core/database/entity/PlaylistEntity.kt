package com.haudio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "playlists")
public data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    public val id: Long = 0L,
    @ColumnInfo(name = "name")
    public val name: String,
    @ColumnInfo(name = "created_at_epoch_sec")
    public val createdAtEpochSec: Long,
    @ColumnInfo(name = "updated_at_epoch_sec")
    public val updatedAtEpochSec: Long,
)
