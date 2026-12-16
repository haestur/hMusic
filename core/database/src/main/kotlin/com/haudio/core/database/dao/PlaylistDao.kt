package com.haudio.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.haudio.core.database.entity.PlaylistEntity
import com.haudio.core.database.entity.PlaylistTrackCrossRef
import com.haudio.core.database.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

public data class PlaylistWithTrackCount(
    public val id: Long,
    public val name: String,
    public val createdAtEpochSec: Long,
    public val updatedAtEpochSec: Long,
    public val trackCount: Int,
)

@Dao
public interface PlaylistDao {

    @Query(
        """
        SELECT
            p.id AS id,
            p.name AS name,
            p.created_at_epoch_sec AS createdAtEpochSec,
            p.updated_at_epoch_sec AS updatedAtEpochSec,
            COUNT(ref.track_id) AS trackCount
        FROM playlists p
        LEFT JOIN playlist_track_cross_ref ref ON p.id = ref.playlist_id
        GROUP BY p.id
        ORDER BY p.updated_at_epoch_sec DESC, p.name COLLATE NOCASE ASC
        """,
    )
    public fun observePlaylistsWithCount(): Flow<List<PlaylistWithTrackCount>>

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playlist_track_cross_ref ref ON t.id = ref.track_id
        WHERE ref.playlist_id = :playlistId
        ORDER BY ref.position ASC, ref.added_at_epoch_sec ASC
        """,
    )
    public fun observeTracksForPlaylist(playlistId: Long): Flow<List<TrackEntity>>

    @Insert
    public suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, updated_at_epoch_sec = :updatedAtEpochSec WHERE id = :playlistId")
    public suspend fun renamePlaylist(
        playlistId: Long,
        name: String,
        updatedAtEpochSec: Long,
    )

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    public suspend fun deletePlaylistById(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public suspend fun insertCrossRef(crossRef: PlaylistTrackCrossRef)

    @Query("SELECT MAX(position) FROM playlist_track_cross_ref WHERE playlist_id = :playlistId")
    public suspend fun getMaxPosition(playlistId: Long): Int?

    @Query("UPDATE playlists SET updated_at_epoch_sec = :updatedAtEpochSec WHERE id = :playlistId")
    public suspend fun touchPlaylist(
        playlistId: Long,
        updatedAtEpochSec: Long,
    )

    @Query("DELETE FROM playlist_track_cross_ref WHERE playlist_id = :playlistId AND track_id = :trackId")
    public suspend fun removeTrackFromPlaylist(
        playlistId: Long,
        trackId: String,
    )

    @Transaction
    public suspend fun appendTrackToPlaylist(
        playlistId: Long,
        trackId: String,
        addedAtEpochSec: Long,
    ) {
        val nextPosition = (getMaxPosition(playlistId) ?: -1) + 1
        insertCrossRef(
            PlaylistTrackCrossRef(
                playlistId = playlistId,
                trackId = trackId,
                position = nextPosition,
                addedAtEpochSec = addedAtEpochSec,
            ),
        )
        touchPlaylist(playlistId = playlistId, updatedAtEpochSec = addedAtEpochSec)
    }
}
