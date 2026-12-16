package com.haudio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "network_sources")
public data class NetworkSourceEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    public val id: Long = 0L,
    @ColumnInfo(name = "name")
    public val name: String,
    @ColumnInfo(name = "type")
    public val type: String,
    @ColumnInfo(name = "host")
    public val host: String,
    @ColumnInfo(name = "port")
    public val port: Int,
    @ColumnInfo(name = "share_or_base_path")
    public val shareOrBasePath: String,
    @ColumnInfo(name = "username")
    public val username: String,
    @ColumnInfo(name = "use_https")
    public val useHttps: Boolean = false,
    @ColumnInfo(name = "added_at_epoch_sec")
    public val addedAtEpochSec: Long = 0L,
)
