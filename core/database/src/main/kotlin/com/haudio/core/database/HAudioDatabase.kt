package com.haudio.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.haudio.core.database.dao.FolderDao
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.PlaylistEntity
import com.haudio.core.database.entity.PlaylistTrackCrossRef
import com.haudio.core.database.entity.TrackEntity
import com.haudio.core.database.entity.WatchedFolderEntity

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        WatchedFolderEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
public abstract class HAudioDatabase : RoomDatabase() {
    public abstract fun trackDao(): TrackDao

    public abstract fun playlistDao(): PlaylistDao

    public abstract fun folderDao(): FolderDao
}
