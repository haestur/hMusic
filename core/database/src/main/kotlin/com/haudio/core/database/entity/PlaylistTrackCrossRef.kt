package com.haudio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "playlist_track_cross_ref",
    primaryKeys = ["playlist_id", "track_id"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlist_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["playlist_id"]),
        Index(value = ["track_id"]),
    ],
)
public data class PlaylistTrackCrossRef(
    @ColumnInfo(name = "playlist_id")
    public val playlistId: Long,
    @ColumnInfo(name = "track_id")
    public val trackId: String,
    @ColumnInfo(name = "position")
    public val position: Int,
    @ColumnInfo(name = "added_at_epoch_sec")
    public val addedAtEpochSec: Long,
)
