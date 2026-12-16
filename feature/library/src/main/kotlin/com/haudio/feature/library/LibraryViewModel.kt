package com.haudio.feature.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.haudio.core.audioengine.PlaybackController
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
import com.haudio.core.model.ShortTrackFilter
import com.haudio.core.model.TrackSortOrder
import com.haudio.core.model.UserPreferences
import com.haudio.core.source.api.LocalLibraryScanner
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
import kotlinx.coroutines.flow.MutableStateFlow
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
    val playlistGridColumns: Int = UserPreferences.DEFAULT_PLAYLIST_COLUMNS,
    val autoScanOnLaunch: Boolean = true,
    val shortTrackFilter: ShortTrackFilter = ShortTrackFilter.OFF,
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
    public data class PlayTrack(
        public val track: AudioTrack,
        public val queue: List<AudioTrack>,
    ) : LibraryUiIntent

    public data class PlayNext(public val track: AudioTrack) : LibraryUiIntent
    public data class AddToQueue(public val track: AudioTrack) : LibraryUiIntent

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
    public data class AddTrackToPlaylist(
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
    private val userPreferencesRepository: UserPreferencesRepository,
    private val playbackController: PlaybackController,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val subTabFlow = MutableStateFlow(LibrarySubTab.TRACKS)
    private val searchQueryFlow = MutableStateFlow("")
    private val sortOrderFlow = MutableStateFlow(TrackSortOrder.TITLE)
    private val hasAudioPermissionFlow = MutableStateFlow(false)
    private var autoScanTriggered = false

    private val preferencesFlow = userPreferencesRepository.preferences
        .distinctUntilChanged()

    private val filteredTracksFlow = combine(
        searchQueryFlow,
        sortOrderFlow,
        preferencesFlow.map { it.shortTrackFilter }.distinctUntilChanged(),
    ) { query, sortOrder, shortFilter ->
        Triple(query.trim(), sortOrder, shortFilter.minDurationMs)
    }.flatMapLatest { (query, sortOrder, minDurationMs) ->
        trackDao.observeTracks(
            query = query,
            sortOrder = sortOrder.name,
            minDurationMs = minDurationMs,
        ).map { entities -> entities.map { it.toDomain() } }
    }.flowOn(ioDispatcher)

    private val allTracksFlow = preferencesFlow
        .map { it.shortTrackFilter.minDurationMs }
        .distinctUntilChanged()
        .flatMapLatest { minDurationMs ->
            trackDao.observeTracks(
                query = "",
                sortOrder = TrackSortOrder.TITLE.name,
                minDurationMs = minDurationMs,
            ).map { entities -> entities.map { it.toDomain() } }
        }
        .flowOn(ioDispatcher)

    private val playlistsFlow = combine(
        playlistDao.observePlaylistsWithCount(),
        playlistDao.observePlaylistArtworks(),
    ) { playlists, artworkRows ->
        val artMap = artworkRows
            .groupBy { it.playlistId }
            .mapValues { (_, rows) ->
                rows.map { it.albumArtUri }
                    .distinct()
                    .take(4)
            }
        playlists.map { row ->
            row.toDomain(artworkUris = artMap[row.id].orEmpty())
        }.toImmutableList()
    }.flowOn(ioDispatcher)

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
        preferencesFlow,
        localLibraryScanner.scanState,
    ) { content, playlists, folders, prefs, scanState ->
        LibraryUiState(
            subTab = content.subTab,
            searchQuery = content.searchQuery,
            sortOrder = content.sortOrder,
            tracks = content.tracks,
            albums = content.albums,
            artists = content.artists,
            playlists = playlists,
            folders = folders,
            playlistGridColumns = prefs.playlistGridColumns,
            autoScanOnLaunch = prefs.autoScanOnLaunch,
            shortTrackFilter = prefs.shortTrackFilter,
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
                if (intent.granted && !wasGranted && !autoScanTriggered) {
                    autoScanTriggered = true
                    triggerScanIfEnabled()
                }
            }

            LibraryUiIntent.TriggerScan -> triggerScan()
            is LibraryUiIntent.PlayTrack -> {
                val index = intent.queue.indexOfFirst { it.id == intent.track.id }.coerceAtLeast(0)
                playbackController.playQueue(tracks = intent.queue, startIndex = index)
            }

            is LibraryUiIntent.PlayNext -> playbackController.playNext(intent.track)
            is LibraryUiIntent.AddToQueue -> playbackController.addToQueue(intent.track)

            is LibraryUiIntent.AddSafFolder -> addSafFolder(intent.uri, intent.name, intent.displayPath)
            is LibraryUiIntent.RemoveSafFolder -> removeSafFolder(intent.uri)
            is LibraryUiIntent.CreatePlaylist -> createPlaylist(intent.name)
            is LibraryUiIntent.RenamePlaylist -> renamePlaylist(intent.playlistId, intent.newName)
            is LibraryUiIntent.DeletePlaylist -> deletePlaylist(intent.playlistId)
            is LibraryUiIntent.AddTrackToPlaylist -> addTrackToPlaylist(intent.playlistId, intent.trackId)
        }
    }

    public fun tracksForFolder(folder: AudioFolder): List<AudioTrack> =
        uiState.value.tracks.filter { track ->
            if (folder.isSafTree) {
                track.uri.startsWith(folder.uri) || track.filePath.startsWith(folder.path)
            } else {
                track.filePath.substringBeforeLast('/') == folder.path
            }
        }

    private fun triggerScanIfEnabled() {
        viewModelScope.launch(ioDispatcher) {
            if (uiState.value.autoScanOnLaunch) {
                val safUris = folderDao.getAllOnce()
                    .filter { it.isSafTree }
                    .map { it.uri }
                localLibraryScanner.scan(safFolderUris = safUris)
            }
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

    private fun buildAlbums(tracks: List<AudioTrack>): ImmutableList<Album> =
        tracks.groupBy { track ->
            val albumArtist = track.albumArtist.ifBlank { track.artist }
            Album.createId(track.album, albumArtist)
        }
            .map { (albumId, albumTracks) ->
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
