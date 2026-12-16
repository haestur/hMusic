package com.haudio.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.haudio.core.database.entity.NetworkSourceEntity
import kotlinx.coroutines.flow.Flow

@Dao
public interface NetworkSourceDao {

    @Query("SELECT * FROM network_sources ORDER BY name COLLATE NOCASE ASC")
    public fun observeAll(): Flow<List<NetworkSourceEntity>>

    @Query("SELECT * FROM network_sources WHERE id = :id LIMIT 1")
    public suspend fun getById(id: Long): NetworkSourceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    public suspend fun upsert(source: NetworkSourceEntity): Long

    @Query("DELETE FROM network_sources WHERE id = :id")
    public suspend fun deleteById(id: Long)
}
