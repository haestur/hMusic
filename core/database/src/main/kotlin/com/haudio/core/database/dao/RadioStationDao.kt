package com.haudio.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.haudio.core.database.entity.RadioStationEntity
import kotlinx.coroutines.flow.Flow

@Dao
public interface RadioStationDao {

    @Query("SELECT * FROM radio_stations ORDER BY name COLLATE NOCASE ASC")
    public fun observeAll(): Flow<List<RadioStationEntity>>

    @Query("SELECT * FROM radio_stations WHERE id = :id LIMIT 1")
    public suspend fun getById(id: Long): RadioStationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    public suspend fun upsert(station: RadioStationEntity): Long

    @Query("DELETE FROM radio_stations WHERE id = :id")
    public suspend fun deleteById(id: Long)
}
