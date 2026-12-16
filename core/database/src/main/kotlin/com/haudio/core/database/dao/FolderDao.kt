package com.haudio.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.haudio.core.database.entity.WatchedFolderEntity
import kotlinx.coroutines.flow.Flow

@Dao
public interface FolderDao {

    @Query("SELECT * FROM watched_folders ORDER BY name COLLATE NOCASE ASC")
    public fun observeAll(): Flow<List<WatchedFolderEntity>>

    @Query("SELECT * FROM watched_folders ORDER BY name COLLATE NOCASE ASC")
    public suspend fun getAllOnce(): List<WatchedFolderEntity>

    @Upsert
    public suspend fun upsert(folder: WatchedFolderEntity)

    @Query("DELETE FROM watched_folders WHERE uri = :uri")
    public suspend fun deleteByUri(uri: String)
}
