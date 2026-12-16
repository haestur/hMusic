package com.haudio.feature.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.PlaylistEntity
import com.haudio.core.database.mapper.toDomain
import com.haudio.core.model.Album
import com.haudio.core.model.Artist
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.Playlist
import com.haudio.core.model.TrackSortOrder
import com.haudio.core.source.api.UserPreferencesRepository
import com.haudio.feature.library.di.DefaultDispatcher
import com.haudio.feature.library.di.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

public enum class SearchFilter {
    ALL,
    TRACKS,
    ALBUMS,
    ARTISTS,
}

@Immutable
public data class SearchUiState(
    val query: String = "",
    val filter: SearchFilter = SearchFilter.ALL,
    val tracks: ImmutableList<AudioTrack> = persistentListOf(),
    val albums: ImmutableList<Album> = persistentListOf(),
    val artists: ImmutableList<Artist> = persistentListOf(),
    val playlists: ImmutableList<Playlist> = persistentListOf(),
    val isSearching: Boolean = false,
)

public sealed interface SearchUiIntent {
    public data class UpdateQuery(public val query: String) : SearchUiIntent
    public data object ClearQuery : SearchUiIntent
    public data class SelectFilter(public val filter: SearchFilter) : SearchUiIntent
    public data class PlayTrack(public val track: AudioTrack) : SearchUiIntent
    public data class PlayNext(public val track: AudioTrack) : SearchUiIntent
    public data class AddToQueue(public val track: AudioTrack) : SearchUiIntent
    public data class SelectArtist(public val artist: Artist) : SearchUiIntent
    public data class AddTrackToPlaylist(
        public val playlistId: Long,
        public val trackId: String,
    ) : SearchUiIntent

    public data class CreatePlaylistAndAddTrack(
        public val playlistName: String,
        public val trackId: String,
    ) : SearchUiIntent
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
public class SearchViewModel @Inject constructor(
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    userPreferencesRepository: UserPreferencesRepository,
    private val playbackController: PlaybackController,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val filterFlow = MutableStateFlow(SearchFilter.ALL)
    private val isSearchingFlow = MutableStateFlow(false)

    private val debouncedQueryFlow = queryFlow
        .map { it.trim() }
        .debounce { query -> if (query.isBlank()) 0L else SEARCH_DEBOUNCE_MS }
        .distinctUntilChanged()

    private val minDurationFlow = userPreferencesRepository.preferences
        .map { it.shortTrackFilter.minDurationMs }
        .distinctUntilChanged()

    private val matchedTracksFlow = combine(
        debouncedQueryFlow,
        minDurationFlow,
    ) { query, minDurationMs ->
        query to minDurationMs
    }.flatMapLatest { (query, minDurationMs) ->
        if (query.isBlank()) {
            isSearchingFlow.value = false
            flowOf(emptyList())
        } else {
            trackDao.observeTracks(
                query = query,
                sortOrder = TrackSortOrder.TITLE.name,
                minDurationMs = minDurationMs,
            ).map { entities ->
                entities.map { it.toDomain() }
            }.onEach {
                isSearchingFlow.value = false
            }
        }
    }.flowOn(ioDispatcher)

    private val groupedResultsFlow = matchedTracksFlow
        .map { tracks ->
            SearchGroupedResults(
                tracks = tracks.toImmutableList(),
                albums = buildAlbums(tracks),
                artists = buildArtists(tracks),
            )
        }
        .flowOn(defaultDispatcher)

    private val playlistsFlow = playlistDao.observePlaylistsWithCount()
        .map { rows -> rows.map { it.toDomain() }.toImmutableList() }
        .flowOn(ioDispatcher)

    public val uiState: StateFlow<SearchUiState> = combine(
        queryFlow,
        filterFlow,
        groupedResultsFlow,
        playlistsFlow,
        isSearchingFlow,
    ) { query, filter, results, playlists, isSearching ->
        SearchUiState(
            query = query,
            filter = filter,
            tracks = results.tracks,
            albums = results.albums,
            artists = results.artists,
            playlists = playlists,
            isSearching = isSearching,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SearchUiState(),
    )

    public fun onIntent(intent: SearchUiIntent) {
        when (intent) {
            is SearchUiIntent.UpdateQuery -> {
                queryFlow.value = intent.query
                isSearchingFlow.value = intent.query.isNotBlank()
            }

            SearchUiIntent.ClearQuery -> {
                queryFlow.value = ""
                isSearchingFlow.value = false
            }

            is SearchUiIntent.SelectFilter -> filterFlow.value = intent.filter

            is SearchUiIntent.PlayTrack -> {
                val tracks = uiState.value.tracks
                val index = tracks.indexOfFirst { it.id == intent.track.id }.coerceAtLeast(0)
                if (tracks.isNotEmpty()) {
                    playbackController.playQueue(tracks = tracks, startIndex = index)
                }
            }

            is SearchUiIntent.PlayNext -> playbackController.playNext(intent.track)
            is SearchUiIntent.AddToQueue -> playbackController.addToQueue(intent.track)

            is SearchUiIntent.SelectArtist -> {
                queryFlow.value = intent.artist.name
                filterFlow.value = SearchFilter.TRACKS
                isSearchingFlow.value = true
            }

            is SearchUiIntent.AddTrackToPlaylist -> {
                viewModelScope.launch(ioDispatcher) {
                    playlistDao.appendTrackToPlaylist(
                        playlistId = intent.playlistId,
                        trackId = intent.trackId,
                        addedAtEpochSec = currentEpochSec(),
                    )
                }
            }

            is SearchUiIntent.CreatePlaylistAndAddTrack -> {
                val trimmed = intent.playlistName.trim()
                if (trimmed.isEmpty()) return
                val now = currentEpochSec()
                viewModelScope.launch(ioDispatcher) {
                    val playlistId = playlistDao.insertPlaylist(
                        PlaylistEntity(
                            name = trimmed,
                            createdAtEpochSec = now,
                            updatedAtEpochSec = now,
                        ),
                    )
                    playlistDao.appendTrackToPlaylist(
                        playlistId = playlistId,
                        trackId = intent.trackId,
                        addedAtEpochSec = now,
                    )
                }
            }
        }
    }

    private fun buildAlbums(tracks: List<AudioTrack>): ImmutableList<Album> =
        tracks.groupBy { track ->
            val albumArtist = track.albumArtist.ifBlank { track.artist }
            Album.createId(track.album, albumArtist)
        }.map { (albumId, albumTracks) ->
            val first = albumTracks.first()
            Album(
                id = albumId,
                title = first.album,
                artist = first.albumArtist.ifBlank { first.artist },
                year = albumTracks.maxOfOrNull { it.year } ?: 0,
                trackCount = albumTracks.size,
                totalDurationMs = albumTracks.sumOf { it.durationMs },
                albumArtUri = albumTracks.firstNotNullOfOrNull { it.albumArtUri },
            )
        }.sortedBy { it.title.lowercase() }.toImmutableList()

    private fun buildArtists(tracks: List<AudioTrack>): ImmutableList<Artist> =
        tracks.groupBy { it.artist }
            .map { (name, artistTracks) ->
                Artist(
                    id = name.lowercase(),
                    name = name,
                    albumCount = artistTracks.map { it.album }.distinct().size,
                    trackCount = artistTracks.size,
                )
            }
            .sortedBy { it.name.lowercase() }
            .toImmutableList()

    private fun currentEpochSec(): Long = System.currentTimeMillis() / 1000L

    private data class SearchGroupedResults(
        val tracks: ImmutableList<AudioTrack>,
        val albums: ImmutableList<Album>,
        val artists: ImmutableList<Artist>,
    )

    public companion object {
        public const val SEARCH_DEBOUNCE_MS: Long = 200L
    }
}
