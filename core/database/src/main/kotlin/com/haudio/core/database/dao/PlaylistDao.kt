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
    public val totalDurationMs: Long = 0L,
)

public data class PlaylistArtworkRow(
    public val playlistId: Long,
    public val albumArtUri: String,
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
            COUNT(ref.track_id) AS trackCount,
            COALESCE(SUM(t.duration_ms), 0) AS totalDurationMs
        FROM playlists p
        LEFT JOIN playlist_track_cross_ref ref ON p.id = ref.playlist_id
        LEFT JOIN tracks t ON ref.track_id = t.id
        GROUP BY p.id
        ORDER BY p.updated_at_epoch_sec DESC, p.name COLLATE NOCASE ASC
        """,
    )
    public fun observePlaylistsWithCount(): Flow<List<PlaylistWithTrackCount>>

    @Query(
        """
        SELECT
            p.id AS id,
            p.name AS name,
            p.created_at_epoch_sec AS createdAtEpochSec,
            p.updated_at_epoch_sec AS updatedAtEpochSec,
            COUNT(ref.track_id) AS trackCount,
            COALESCE(SUM(t.duration_ms), 0) AS totalDurationMs
        FROM playlists p
        LEFT JOIN playlist_track_cross_ref ref ON p.id = ref.playlist_id
        LEFT JOIN tracks t ON ref.track_id = t.id
        WHERE p.id = :playlistId
        GROUP BY p.id
        """,
    )
    public fun observePlaylistById(playlistId: Long): Flow<PlaylistWithTrackCount?>

    @Query(
        """
        SELECT
            ref.playlist_id AS playlistId,
            t.album_art_uri AS albumArtUri
        FROM playlist_track_cross_ref ref
        INNER JOIN tracks t ON ref.track_id = t.id
        WHERE t.album_art_uri IS NOT NULL AND t.album_art_uri != ''
        ORDER BY ref.playlist_id ASC, ref.position ASC, ref.added_at_epoch_sec ASC
        """,
    )
    public fun observePlaylistArtworks(): Flow<List<PlaylistArtworkRow>>

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playlist_track_cross_ref ref ON t.id = ref.track_id
        WHERE ref.playlist_id = :playlistId
        ORDER BY ref.position ASC, ref.added_at_epoch_sec ASC
        """,
    )
    public fun observeTracksForPlaylist(playlistId: Long): Flow<List<TrackEntity>>

    @Query(
        """
        SELECT
            p.id AS id,
            p.name AS name,
            p.created_at_epoch_sec AS createdAtEpochSec,
            p.updated_at_epoch_sec AS updatedAtEpochSec,
            COUNT(ref.track_id) AS trackCount,
            COALESCE(SUM(t.duration_ms), 0) AS totalDurationMs
        FROM playlists p
        LEFT JOIN playlist_track_cross_ref ref ON p.id = ref.playlist_id
        LEFT JOIN tracks t ON ref.track_id = t.id
        GROUP BY p.id
        ORDER BY p.updated_at_epoch_sec DESC, p.name COLLATE NOCASE ASC
        """,
    )
    public suspend fun getPlaylistsWithCountOnce(): List<PlaylistWithTrackCount>

    @Query(
        """
        SELECT
            p.id AS id,
            p.name AS name,
            p.created_at_epoch_sec AS createdAtEpochSec,
            p.updated_at_epoch_sec AS updatedAtEpochSec,
            COUNT(ref.track_id) AS trackCount,
            COALESCE(SUM(t.duration_ms), 0) AS totalDurationMs
        FROM playlists p
        LEFT JOIN playlist_track_cross_ref ref ON p.id = ref.playlist_id
        LEFT JOIN tracks t ON ref.track_id = t.id
        WHERE p.id = :playlistId
        GROUP BY p.id
        """,
    )
    public suspend fun getPlaylistByIdOnce(playlistId: Long): PlaylistWithTrackCount?

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playlist_track_cross_ref ref ON t.id = ref.track_id
        WHERE ref.playlist_id = :playlistId
        ORDER BY ref.position ASC, ref.added_at_epoch_sec ASC
        """,
    )
    public suspend fun getTracksForPlaylistOnce(playlistId: Long): List<TrackEntity>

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
