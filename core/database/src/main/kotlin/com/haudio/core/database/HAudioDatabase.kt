package com.haudio.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.TrackEntity

@Database(
    entities = [TrackEntity::class],
    version = 1,
    exportSchema = true,
)
public abstract class HAudioDatabase : RoomDatabase() {
    public abstract fun trackDao(): TrackDao
}
