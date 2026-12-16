package com.haudio.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.haudio.core.database.dao.FolderDao
import com.haudio.core.database.dao.NetworkSourceDao
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.RadioStationDao
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.NetworkSourceEntity
import com.haudio.core.database.entity.PlaylistEntity
import com.haudio.core.database.entity.PlaylistTrackCrossRef
import com.haudio.core.database.entity.RadioStationEntity
import com.haudio.core.database.entity.TrackEntity
import com.haudio.core.database.entity.WatchedFolderEntity

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        WatchedFolderEntity::class,
        NetworkSourceEntity::class,
        RadioStationEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
public abstract class HAudioDatabase : RoomDatabase() {
    public abstract fun trackDao(): TrackDao

    public abstract fun playlistDao(): PlaylistDao

    public abstract fun folderDao(): FolderDao

    public abstract fun networkSourceDao(): NetworkSourceDao

    public abstract fun radioStationDao(): RadioStationDao
}
