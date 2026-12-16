package com.haudio.feature.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.PlaylistEntity
import com.haudio.core.database.mapper.toDomain
import com.haudio.core.model.Album
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.Playlist
import com.haudio.core.source.api.UserPreferencesRepository
import com.haudio.feature.library.di.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
public data class AlbumDetailUiState(
    val album: Album? = null,
    val tracks: ImmutableList<AudioTrack> = persistentListOf(),
    val playlists: ImmutableList<Playlist> = persistentListOf(),
    val qualitySummary: String = "",
    val isLoading: Boolean = true,
)

public sealed interface AlbumDetailUiIntent {
    public data object PlayAlbum : AlbumDetailUiIntent
    public data object ShuffleAlbum : AlbumDetailUiIntent
    public data class PlayTrack(public val index: Int) : AlbumDetailUiIntent
    public data class PlayNext(public val track: AudioTrack) : AlbumDetailUiIntent
    public data class AddToQueue(public val track: AudioTrack) : AlbumDetailUiIntent
    public data class AddTrackToPlaylist(
        public val playlistId: Long,
        public val trackId: String,
    ) : AlbumDetailUiIntent

    public data class CreatePlaylistAndAddTrack(
        public val playlistName: String,
        public val trackId: String,
    ) : AlbumDetailUiIntent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
public class AlbumDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    userPreferencesRepository: UserPreferencesRepository,
    private val playbackController: PlaybackController,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val albumId: String = savedStateHandle.get<String>(ARG_ALBUM_ID).orEmpty()

    private val albumTracksFlow = userPreferencesRepository.preferences
        .map { it.shortTrackFilter.minDurationMs }
        .distinctUntilChanged()
        .flatMapLatest { minDurationMs ->
            trackDao.observeTracks(
                query = "",
                sortOrder = "TITLE",
                minDurationMs = minDurationMs,
            ).map { entities ->
                entities.asSequence()
                    .map { it.toDomain() }
                    .filter { track ->
                        val artist = track.albumArtist.ifBlank { track.artist }
                        Album.createId(track.album, artist) == albumId
                    }
                    .sortedWith(
                        compareBy<AudioTrack>(
                            { it.discNumber },
                            { it.trackNumber },
                            { it.title.lowercase() },
                        ),
                    )
                    .toList()
            }
        }
        .flowOn(ioDispatcher)

    private val playlistsFlow = playlistDao.observePlaylistsWithCount()
        .map { rows -> rows.map { it.toDomain() }.toImmutableList() }
        .flowOn(ioDispatcher)

    public val uiState: StateFlow<AlbumDetailUiState> = combine(
        albumTracksFlow,
        playlistsFlow,
    ) { tracks, playlists ->
        val first = tracks.firstOrNull()
        val album = first?.let {
            Album(
                id = albumId,
                title = it.album,
                artist = it.albumArtist.ifBlank { it.artist },
                year = tracks.maxOfOrNull { item -> item.year } ?: 0,
                trackCount = tracks.size,
                totalDurationMs = tracks.sumOf { item -> item.durationMs },
                albumArtUri = tracks.firstNotNullOfOrNull { item -> item.albumArtUri },
            )
        }
        AlbumDetailUiState(
            album = album,
            tracks = tracks.toImmutableList(),
            playlists = playlists,
            qualitySummary = buildQualitySummary(tracks),
            isLoading = false,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AlbumDetailUiState(),
    )

    public fun onIntent(intent: AlbumDetailUiIntent) {
        when (intent) {
            AlbumDetailUiIntent.PlayAlbum -> {
                val tracks = uiState.value.tracks
                if (tracks.isNotEmpty()) {
                    playbackController.playQueue(tracks = tracks, startIndex = 0, shuffle = false)
                }
            }

            AlbumDetailUiIntent.ShuffleAlbum -> {
                val tracks = uiState.value.tracks
                if (tracks.isNotEmpty()) {
                    val startIndex = tracks.indices.random()
                    playbackController.playQueue(tracks = tracks, startIndex = startIndex, shuffle = true)
                }
            }

            is AlbumDetailUiIntent.PlayTrack -> {
                val tracks = uiState.value.tracks
                if (intent.index in tracks.indices) {
                    playbackController.playQueue(tracks = tracks, startIndex = intent.index, shuffle = false)
                }
            }

            is AlbumDetailUiIntent.PlayNext -> playbackController.playNext(intent.track)
            is AlbumDetailUiIntent.AddToQueue -> playbackController.addToQueue(intent.track)

            is AlbumDetailUiIntent.AddTrackToPlaylist -> {
                viewModelScope.launch(ioDispatcher) {
                    playlistDao.appendTrackToPlaylist(
                        playlistId = intent.playlistId,
                        trackId = intent.trackId,
                        addedAtEpochSec = currentEpochSec(),
                    )
                }
            }

            is AlbumDetailUiIntent.CreatePlaylistAndAddTrack -> {
                val trimmed = intent.playlistName.trim()
                if (trimmed.isEmpty()) return
                val now = currentEpochSec()
                viewModelScope.launch(ioDispatcher) {
                    val newId = playlistDao.insertPlaylist(
                        PlaylistEntity(
                            name = trimmed,
                            createdAtEpochSec = now,
                            updatedAtEpochSec = now,
                        ),
                    )
                    playlistDao.appendTrackToPlaylist(
                        playlistId = newId,
                        trackId = intent.trackId,
                        addedAtEpochSec = now,
                    )
                }
            }
        }
    }

    private fun buildQualitySummary(tracks: List<AudioTrack>): String {
        val reference = tracks.maxByOrNull { it.sampleRateHz.toLong() * it.bitDepth.coerceAtLeast(1) }
            ?: return ""
        return formatBadgeText(reference)
    }

    private fun currentEpochSec(): Long = System.currentTimeMillis() / 1000L

    public companion object {
        public const val ARG_ALBUM_ID: String = "albumId"
    }
}
