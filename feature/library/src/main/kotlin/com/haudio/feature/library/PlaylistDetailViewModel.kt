package com.haudio.feature.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.mapper.toDomain
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.Playlist
import com.haudio.feature.library.di.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
public data class PlaylistDetailUiState(
    val playlist: Playlist? = null,
    val tracks: ImmutableList<AudioTrack> = persistentListOf(),
    val availableTracks: ImmutableList<AudioTrack> = persistentListOf(),
    val isLoading: Boolean = true,
)

public sealed interface PlaylistDetailUiIntent {
    public data object PlayAll : PlaylistDetailUiIntent
    public data object ShuffleAll : PlaylistDetailUiIntent
    public data class PlayTrack(public val index: Int) : PlaylistDetailUiIntent
    public data class PlayNext(public val track: AudioTrack) : PlaylistDetailUiIntent
    public data class AddToQueue(public val track: AudioTrack) : PlaylistDetailUiIntent
    public data class AddTrack(public val trackId: String) : PlaylistDetailUiIntent
    public data class RemoveTrack(public val trackId: String) : PlaylistDetailUiIntent
}

@HiltViewModel
public class PlaylistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val playlistDao: PlaylistDao,
    trackDao: TrackDao,
    private val playbackController: PlaybackController,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val playlistId: Long = savedStateHandle.get<Long>(ARG_PLAYLIST_ID) ?: -1L

    private val playlistFlow = playlistDao.observePlaylistById(playlistId)
        .map { row -> row?.toDomain() }
        .flowOn(ioDispatcher)

    private val playlistTracksFlow = playlistDao.observeTracksForPlaylist(playlistId)
        .map { entities -> entities.map { it.toDomain() }.toImmutableList() }
        .flowOn(ioDispatcher)

    private val availableTracksFlow = trackDao.observeTracks()
        .map { entities -> entities.map { it.toDomain() }.toImmutableList() }
        .flowOn(ioDispatcher)

    public val uiState: StateFlow<PlaylistDetailUiState> = combine(
        playlistFlow,
        playlistTracksFlow,
        availableTracksFlow,
    ) { playlist, tracks, available ->
        PlaylistDetailUiState(
            playlist = playlist,
            tracks = tracks,
            availableTracks = available,
            isLoading = false,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlaylistDetailUiState(),
    )

    public fun onIntent(intent: PlaylistDetailUiIntent) {
        when (intent) {
            PlaylistDetailUiIntent.PlayAll -> {
                val tracks = uiState.value.tracks
                if (tracks.isNotEmpty()) {
                    playbackController.playQueue(tracks = tracks, startIndex = 0, shuffle = false)
                }
            }

            PlaylistDetailUiIntent.ShuffleAll -> {
                val tracks = uiState.value.tracks
                if (tracks.isNotEmpty()) {
                    playbackController.playQueue(
                        tracks = tracks,
                        startIndex = tracks.indices.random(),
                        shuffle = true,
                    )
                }
            }

            is PlaylistDetailUiIntent.PlayTrack -> {
                val tracks = uiState.value.tracks
                if (intent.index in tracks.indices) {
                    playbackController.playQueue(tracks = tracks, startIndex = intent.index, shuffle = false)
                }
            }

            is PlaylistDetailUiIntent.PlayNext -> playbackController.playNext(intent.track)
            is PlaylistDetailUiIntent.AddToQueue -> playbackController.addToQueue(intent.track)

            is PlaylistDetailUiIntent.AddTrack -> {
                viewModelScope.launch(ioDispatcher) {
                    playlistDao.appendTrackToPlaylist(
                        playlistId = playlistId,
                        trackId = intent.trackId,
                        addedAtEpochSec = System.currentTimeMillis() / 1000L,
                    )
                }
            }

            is PlaylistDetailUiIntent.RemoveTrack -> {
                viewModelScope.launch(ioDispatcher) {
                    playlistDao.removeTrackFromPlaylist(
                        playlistId = playlistId,
                        trackId = intent.trackId,
                    )
                }
            }
        }
    }

    public companion object {
        public const val ARG_PLAYLIST_ID: String = "playlistId"
    }
}
