package com.haudio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "watched_folders")
public data class WatchedFolderEntity(
    @PrimaryKey
    @ColumnInfo(name = "uri")
    public val uri: String,
    @ColumnInfo(name = "name")
    public val name: String,
    @ColumnInfo(name = "display_path")
    public val displayPath: String,
    @ColumnInfo(name = "is_saf_tree")
    public val isSafTree: Boolean,
    @ColumnInfo(name = "added_at_epoch_sec")
    public val addedAtEpochSec: Long,
)
