package com.haudio.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.haudio.core.database.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
public interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY title ASC")
    public fun observeAll(): Flow<List<TrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    public suspend fun upsertAll(tracks: List<TrackEntity>)
}
