package com.haudio.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.haudio.core.database.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
public interface TrackDao {

    @Query(
        """
        SELECT * FROM tracks
        WHERE duration_ms >= :minDurationMs
            AND (
                :query = ''
                OR title LIKE '%' || :query || '%'
                OR artist LIKE '%' || :query || '%'
                OR album LIKE '%' || :query || '%'
            )
        ORDER BY
            CASE WHEN :sortOrder = 'TITLE' THEN title END COLLATE NOCASE ASC,
            CASE WHEN :sortOrder = 'ARTIST' THEN artist END COLLATE NOCASE ASC,
            CASE WHEN :sortOrder = 'ALBUM' THEN album END COLLATE NOCASE ASC,
            CASE WHEN :sortOrder = 'DATE_ADDED' THEN date_added_epoch_sec END DESC,
            title COLLATE NOCASE ASC
        """,
    )
    public fun observeTracks(
        query: String = "",
        sortOrder: String = "TITLE",
        minDurationMs: Long = 0L,
    ): Flow<List<TrackEntity>>

    @Query(
        """
        SELECT * FROM tracks
        WHERE title LIKE '%' || :query || '%'
            OR artist LIKE '%' || :query || '%'
            OR album LIKE '%' || :query || '%'
        ORDER BY title COLLATE NOCASE ASC
        """,
    )
    public fun search(query: String): Flow<List<TrackEntity>>

    @Query("SELECT id FROM tracks WHERE source_id = :sourceId")
    public suspend fun getIdsBySource(sourceId: String): List<String>

    @Query(
        """
        SELECT * FROM tracks
        WHERE duration_ms >= :minDurationMs
        ORDER BY title COLLATE NOCASE ASC
        """,
    )
    public suspend fun getAllTracksOnce(minDurationMs: Long = 0L): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    public suspend fun getTrackById(id: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE uri = :uri LIMIT 1")
    public suspend fun getTrackByUri(uri: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE album_art_uri = :artUri LIMIT 1")
    public suspend fun getTrackByAlbumArtUri(artUri: String): TrackEntity?

    @Query(
        """
        UPDATE tracks
        SET format = CASE WHEN :format <> '' THEN :format ELSE format END,
            sample_rate_hz = CASE WHEN :sampleRateHz > 0 THEN :sampleRateHz ELSE sample_rate_hz END,
            bit_depth = CASE WHEN :bitDepth > 0 THEN :bitDepth ELSE bit_depth END,
            bitrate_kbps = CASE WHEN :bitrateKbps > 0 THEN :bitrateKbps ELSE bitrate_kbps END
        WHERE id = :id
        """,
    )
    public suspend fun updateTechnicalMetadata(
        id: String,
        format: String,
        sampleRateHz: Int,
        bitDepth: Int,
        bitrateKbps: Int,
    )

    @Query(
        """
        SELECT * FROM tracks
        WHERE duration_ms >= :minDurationMs
            AND (
                title LIKE '%' || :query || '%'
                OR artist LIKE '%' || :query || '%'
                OR album LIKE '%' || :query || '%'
            )
        ORDER BY title COLLATE NOCASE ASC
        """,
    )
    public suspend fun searchTracksOnce(
        query: String,
        minDurationMs: Long = 0L,
    ): List<TrackEntity>

    @Upsert
    public suspend fun upsertAll(tracks: List<TrackEntity>)

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    public suspend fun deleteByIds(ids: List<String>)

    @Transaction
    public suspend fun syncSourceTracks(
        sourceId: String,
        incomingTracks: List<TrackEntity>,
    ): Int {
        val existingIds = getIdsBySource(sourceId).toSet()
        val incomingIds = incomingTracks.asSequence().map { it.id }.toSet()
        val removedIds = (existingIds - incomingIds).toList()

        removedIds.chunked(SQLITE_BIND_LIMIT).forEach { chunk ->
            deleteByIds(chunk)
        }
        incomingTracks.chunked(SQLITE_BIND_LIMIT).forEach { chunk ->
            upsertAll(chunk)
        }
        return removedIds.size
    }

    public companion object {
        private const val SQLITE_BIND_LIMIT = 500
    }
}
