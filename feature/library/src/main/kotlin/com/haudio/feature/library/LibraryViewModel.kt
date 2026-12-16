package com.haudio.feature.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.haudio.core.database.dao.FolderDao
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.PlaylistEntity
import com.haudio.core.database.entity.WatchedFolderEntity
import com.haudio.core.database.mapper.toDomain
import com.haudio.core.model.Album
import com.haudio.core.model.Artist
import com.haudio.core.model.AudioFolder
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.LibraryScanState
import com.haudio.core.model.Playlist
import com.haudio.core.model.TrackSortOrder
import com.haudio.core.source.api.LocalLibraryScanner
import com.haudio.feature.library.di.DefaultDispatcher
import com.haudio.feature.library.di.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

public enum class LibrarySubTab {
    TRACKS,
    ALBUMS,
    ARTISTS,
}

@Immutable
public data class LibraryUiState(
    val subTab: LibrarySubTab = LibrarySubTab.TRACKS,
    val searchQuery: String = "",
    val sortOrder: TrackSortOrder = TrackSortOrder.TITLE,
    val tracks: ImmutableList<AudioTrack> = persistentListOf(),
    val albums: ImmutableList<Album> = persistentListOf(),
    val artists: ImmutableList<Artist> = persistentListOf(),
    val playlists: ImmutableList<Playlist> = persistentListOf(),
    val folders: ImmutableList<AudioFolder> = persistentListOf(),
    val selectedPlaylist: Playlist? = null,
    val selectedPlaylistTracks: ImmutableList<AudioTrack> = persistentListOf(),
    val scanState: LibraryScanState = LibraryScanState.Idle,
    val hasAudioPermission: Boolean = false,
    val isLoading: Boolean = true,
)

public sealed interface LibraryUiIntent {
    public data class SelectSubTab(public val subTab: LibrarySubTab) : LibraryUiIntent
    public data class UpdateSearchQuery(public val query: String) : LibraryUiIntent
    public data class UpdateSortOrder(public val sortOrder: TrackSortOrder) : LibraryUiIntent
    public data class UpdatePermissionStatus(public val granted: Boolean) : LibraryUiIntent
    public data object TriggerScan : LibraryUiIntent
    public data class AddSafFolder(
        public val uri: String,
        public val name: String,
        public val displayPath: String,
    ) : LibraryUiIntent

    public data class RemoveSafFolder(public val uri: String) : LibraryUiIntent
    public data class CreatePlaylist(public val name: String) : LibraryUiIntent
    public data class RenamePlaylist(
        public val playlistId: Long,
        public val newName: String,
    ) : LibraryUiIntent

    public data class DeletePlaylist(public val playlistId: Long) : LibraryUiIntent
    public data class SelectPlaylist(public val playlistId: Long?) : LibraryUiIntent
    public data class AddTrackToPlaylist(
        public val playlistId: Long,
        public val trackId: String,
    ) : LibraryUiIntent

    public data class RemoveTrackFromPlaylist(
        public val playlistId: Long,
        public val trackId: String,
    ) : LibraryUiIntent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
public class LibraryViewModel @Inject constructor(
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val folderDao: FolderDao,
    private val localLibraryScanner: LocalLibraryScanner,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val subTabFlow = MutableStateFlow(LibrarySubTab.TRACKS)
    private val searchQueryFlow = MutableStateFlow("")
    private val sortOrderFlow = MutableStateFlow(TrackSortOrder.TITLE)
    private val selectedPlaylistIdFlow = MutableStateFlow<Long?>(null)
    private val hasAudioPermissionFlow = MutableStateFlow(false)

    private val filteredTracksFlow = combine(
        searchQueryFlow,
        sortOrderFlow,
    ) { query, sortOrder ->
        query.trim() to sortOrder
    }.flatMapLatest { (query, sortOrder) ->
        trackDao.observeTracks(query = query, sortOrder = sortOrder.name)
            .map { entities -> entities.map { it.toDomain() } }
    }.flowOn(ioDispatcher)

    private val allTracksFlow = trackDao.observeTracks(query = "", sortOrder = TrackSortOrder.TITLE.name)
        .map { entities -> entities.map { it.toDomain() } }
        .flowOn(ioDispatcher)

    private val playlistsFlow = playlistDao.observePlaylistsWithCount()
        .map { items -> items.map { it.toDomain() }.toImmutableList() }
        .flowOn(ioDispatcher)

    private val selectedPlaylistTracksFlow = selectedPlaylistIdFlow
        .flatMapLatest { playlistId ->
            if (playlistId == null) {
                flowOf(persistentListOf())
            } else {
                playlistDao.observeTracksForPlaylist(playlistId)
                    .map { entities -> entities.map { it.toDomain() }.toImmutableList() }
            }
        }
        .flowOn(ioDispatcher)

    private val foldersFlow = combine(
        folderDao.observeAll(),
        allTracksFlow,
    ) { watchedEntities, allTracks ->
        buildAudioFolders(watchedEntities, allTracks)
    }.flowOn(defaultDispatcher)

    private val libraryContentFlow = combine(
        subTabFlow,
        searchQueryFlow,
        sortOrderFlow,
        filteredTracksFlow,
        hasAudioPermissionFlow,
    ) { subTab, query, sortOrder, tracks, hasPermission ->
        LibraryContentSnapshot(
            subTab = subTab,
            searchQuery = query,
            sortOrder = sortOrder,
            tracks = tracks.toImmutableList(),
            albums = buildAlbums(tracks),
            artists = buildArtists(tracks),
            hasAudioPermission = hasPermission,
        )
    }.flowOn(defaultDispatcher)

    public val uiState: StateFlow<LibraryUiState> = combine(
        libraryContentFlow,
        playlistsFlow,
        foldersFlow,
        selectedPlaylistIdFlow,
        selectedPlaylistTracksFlow,
        localLibraryScanner.scanState,
    ) { values ->
        val content = values[0] as LibraryContentSnapshot
        @Suppress("UNCHECKED_CAST")
        val playlists = values[1] as ImmutableList<Playlist>
        @Suppress("UNCHECKED_CAST")
        val folders = values[2] as ImmutableList<AudioFolder>
        val selectedPlaylistId = values[3] as Long?
        @Suppress("UNCHECKED_CAST")
        val selectedPlaylistTracks = values[4] as ImmutableList<AudioTrack>
        val scanState = values[5] as LibraryScanState

        LibraryUiState(
            subTab = content.subTab,
            searchQuery = content.searchQuery,
            sortOrder = content.sortOrder,
            tracks = content.tracks,
            albums = content.albums,
            artists = content.artists,
            playlists = playlists,
            folders = folders,
            selectedPlaylist = playlists.firstOrNull { it.id == selectedPlaylistId },
            selectedPlaylistTracks = selectedPlaylistTracks,
            scanState = scanState,
            hasAudioPermission = content.hasAudioPermission,
            isLoading = false,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LibraryUiState(),
    )

    public fun onIntent(intent: LibraryUiIntent) {
        when (intent) {
            is LibraryUiIntent.SelectSubTab -> subTabFlow.value = intent.subTab
            is LibraryUiIntent.UpdateSearchQuery -> searchQueryFlow.value = intent.query
            is LibraryUiIntent.UpdateSortOrder -> sortOrderFlow.value = intent.sortOrder
            is LibraryUiIntent.UpdatePermissionStatus -> {
                val wasGranted = hasAudioPermissionFlow.value
                hasAudioPermissionFlow.value = intent.granted
                if (intent.granted && !wasGranted) {
                    triggerScan()
                }
            }

            LibraryUiIntent.TriggerScan -> triggerScan()
            is LibraryUiIntent.AddSafFolder -> addSafFolder(intent.uri, intent.name, intent.displayPath)
            is LibraryUiIntent.RemoveSafFolder -> removeSafFolder(intent.uri)
            is LibraryUiIntent.CreatePlaylist -> createPlaylist(intent.name)
            is LibraryUiIntent.RenamePlaylist -> renamePlaylist(intent.playlistId, intent.newName)
            is LibraryUiIntent.DeletePlaylist -> deletePlaylist(intent.playlistId)
            is LibraryUiIntent.SelectPlaylist -> selectedPlaylistIdFlow.value = intent.playlistId
            is LibraryUiIntent.AddTrackToPlaylist -> addTrackToPlaylist(intent.playlistId, intent.trackId)
            is LibraryUiIntent.RemoveTrackFromPlaylist -> removeTrackFromPlaylist(intent.playlistId, intent.trackId)
        }
    }

    private fun triggerScan() {
        viewModelScope.launch(ioDispatcher) {
            val safUris = folderDao.getAllOnce()
                .filter { it.isSafTree }
                .map { it.uri }
            localLibraryScanner.scan(safFolderUris = safUris)
        }
    }

    private fun addSafFolder(
        uri: String,
        name: String,
        displayPath: String,
    ) {
        viewModelScope.launch(ioDispatcher) {
            folderDao.upsert(
                WatchedFolderEntity(
                    uri = uri,
                    name = name,
                    displayPath = displayPath,
                    isSafTree = true,
                    addedAtEpochSec = currentEpochSec(),
                ),
            )
            val safUris = folderDao.getAllOnce()
                .filter { it.isSafTree }
                .map { it.uri }
            localLibraryScanner.scan(safFolderUris = safUris)
        }
    }

    private fun removeSafFolder(uri: String) {
        viewModelScope.launch(ioDispatcher) {
            folderDao.deleteByUri(uri)
            val safUris = folderDao.getAllOnce()
                .filter { it.isSafTree }
                .map { it.uri }
            localLibraryScanner.scan(safFolderUris = safUris)
        }
    }

    private fun createPlaylist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val now = currentEpochSec()
        viewModelScope.launch(ioDispatcher) {
            playlistDao.insertPlaylist(
                PlaylistEntity(
                    name = trimmed,
                    createdAtEpochSec = now,
                    updatedAtEpochSec = now,
                ),
            )
        }
    }

    private fun renamePlaylist(
        playlistId: Long,
        newName: String,
    ) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch(ioDispatcher) {
            playlistDao.renamePlaylist(
                playlistId = playlistId,
                name = trimmed,
                updatedAtEpochSec = currentEpochSec(),
            )
        }
    }

    private fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch(ioDispatcher) {
            playlistDao.deletePlaylistById(playlistId)
            if (selectedPlaylistIdFlow.value == playlistId) {
                selectedPlaylistIdFlow.value = null
            }
        }
    }

    private fun addTrackToPlaylist(
        playlistId: Long,
        trackId: String,
    ) {
        viewModelScope.launch(ioDispatcher) {
            playlistDao.appendTrackToPlaylist(
                playlistId = playlistId,
                trackId = trackId,
                addedAtEpochSec = currentEpochSec(),
            )
        }
    }

    private fun removeTrackFromPlaylist(
        playlistId: Long,
        trackId: String,
    ) {
        viewModelScope.launch(ioDispatcher) {
            playlistDao.removeTrackFromPlaylist(
                playlistId = playlistId,
                trackId = trackId,
            )
        }
    }

    private fun buildAlbums(tracks: List<AudioTrack>): ImmutableList<Album> =
        tracks.groupBy { "${it.album}__${it.albumArtist.ifBlank { it.artist }}" }
            .map { (key, albumTracks) ->
                val first = albumTracks.first()
                Album(
                    id = key,
                    title = first.album,
                    artist = first.albumArtist.ifBlank { first.artist },
                    year = albumTracks.maxOfOrNull { it.year } ?: 0,
                    trackCount = albumTracks.size,
                    totalDurationMs = albumTracks.sumOf { it.durationMs },
                    albumArtUri = albumTracks.firstNotNullOfOrNull { it.albumArtUri },
                )
            }
            .sortedBy { it.title.lowercase() }
            .toImmutableList()

    private fun buildArtists(tracks: List<AudioTrack>): ImmutableList<Artist> =
        tracks.groupBy { it.artist }
            .map { (artistName, artistTracks) ->
                Artist(
                    id = artistName.lowercase(),
                    name = artistName,
                    albumCount = artistTracks.map { it.album }.distinct().size,
                    trackCount = artistTracks.size,
                )
            }
            .sortedBy { it.name.lowercase() }
            .toImmutableList()

    private fun buildAudioFolders(
        watchedEntities: List<WatchedFolderEntity>,
        tracks: List<AudioTrack>,
    ): ImmutableList<AudioFolder> {
        val safFolders = watchedEntities.map { entity ->
            val count = tracks.count { track ->
                track.uri.startsWith(entity.uri) ||
                    track.filePath.startsWith(entity.displayPath)
            }
            entity.toDomain(trackCount = count)
        }

        val watchedPaths = safFolders.map { it.path }.toSet()
        val discoveredFolders = tracks
            .mapNotNull { track ->
                val path = track.filePath
                if (path.startsWith("content://") || !path.contains('/')) {
                    null
                } else {
                    path.substringBeforeLast('/')
                }
            }
            .groupingBy { it }
            .eachCount()
            .filterKeys { it !in watchedPaths && it.isNotBlank() }
            .map { (folderPath, count) ->
                val folderName = folderPath.substringAfterLast('/').ifBlank { folderPath }
                AudioFolder(
                    id = "fs_$folderPath",
                    uri = folderPath,
                    name = folderName,
                    path = folderPath,
                    trackCount = count,
                    isSafTree = false,
                )
            }
            .sortedBy { it.name.lowercase() }

        return (safFolders + discoveredFolders).toImmutableList()
    }

    private fun currentEpochSec(): Long = System.currentTimeMillis() / 1000L

    private data class LibraryContentSnapshot(
        val subTab: LibrarySubTab,
        val searchQuery: String,
        val sortOrder: TrackSortOrder,
        val tracks: ImmutableList<AudioTrack>,
        val albums: ImmutableList<Album>,
        val artists: ImmutableList<Artist>,
        val hasAudioPermission: Boolean,
    )
}
