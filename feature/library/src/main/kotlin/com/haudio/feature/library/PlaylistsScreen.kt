package com.haudio.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.Playlist
import kotlinx.collections.immutable.ImmutableList

@Composable
public fun PlaylistsRoute(
    onTrackClick: (AudioTrack) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    PlaylistsScreen(
        playlists = state.playlists,
        selectedPlaylist = state.selectedPlaylist,
        selectedPlaylistTracks = state.selectedPlaylistTracks,
        availableTracks = state.tracks,
        onIntent = viewModel::onIntent,
        onTrackClick = onTrackClick,
        modifier = modifier,
    )
}

@Composable
public fun PlaylistsScreen(
    playlists: ImmutableList<Playlist>,
    selectedPlaylist: Playlist?,
    selectedPlaylistTracks: ImmutableList<AudioTrack>,
    availableTracks: ImmutableList<AudioTrack>,
    onIntent: (LibraryUiIntent) -> Unit,
    onTrackClick: (AudioTrack) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var playlistToRename by remember { mutableStateOf<Playlist?>(null) }
    var showAddTracksDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (selectedPlaylist == null) {
                        showCreateDialog = true
                    } else {
                        showAddTracksDialog = true
                    }
                },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = if (selectedPlaylist == null) {
                        "Создать плейлист"
                    } else {
                        "Добавить треки в плейлист"
                    },
                )
            }
        },
    ) { innerPadding ->
        if (selectedPlaylist != null) {
            PlaylistDetailContent(
                playlist = selectedPlaylist,
                tracks = selectedPlaylistTracks,
                onBackClick = { onIntent(LibraryUiIntent.SelectPlaylist(null)) },
                onTrackClick = onTrackClick,
                onRemoveTrackClick = { track ->
                    onIntent(LibraryUiIntent.RemoveTrackFromPlaylist(selectedPlaylist.id, track.id))
                },
                modifier = Modifier.padding(innerPadding),
            )
        } else if (playlists.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Плейлистов пока нет. Нажмите +, чтобы создать первый.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                items(
                    items = playlists,
                    key = { it.id },
                ) { playlist ->
                    PlaylistListItem(
                        playlist = playlist,
                        onClick = { onIntent(LibraryUiIntent.SelectPlaylist(playlist.id)) },
                        onRenameClick = { playlistToRename = playlist },
                        onDeleteClick = { onIntent(LibraryUiIntent.DeletePlaylist(playlist.id)) },
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = "Новый плейлист",
            initialName = "",
            confirmLabel = "Создать",
            onConfirm = { name ->
                onIntent(LibraryUiIntent.CreatePlaylist(name))
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false },
        )
    }

    val renameTarget = playlistToRename
    if (renameTarget != null) {
        PlaylistNameDialog(
            title = "Переименовать плейлист",
            initialName = renameTarget.name,
            confirmLabel = "Сохранить",
            onConfirm = { newName ->
                onIntent(LibraryUiIntent.RenamePlaylist(renameTarget.id, newName))
                playlistToRename = null
            },
            onDismiss = { playlistToRename = null },
        )
    }

    if (showAddTracksDialog && selectedPlaylist != null) {
        SelectTrackForPlaylistDialog(
            playlist = selectedPlaylist,
            availableTracks = availableTracks,
            onSelectTrack = { track ->
                onIntent(LibraryUiIntent.AddTrackToPlaylist(selectedPlaylist.id, track.id))
                showAddTracksDialog = false
            },
            onDismiss = { showAddTracksDialog = false },
        )
    }
}

@Composable
private fun PlaylistListItem(
    playlist: Playlist,
    onClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${playlist.trackCount} трек(ов)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRenameClick) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "Переименовать",
            )
        }
        IconButton(onClick = onDeleteClick) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Удалить",
            )
        }
    }
}

@Composable
private fun PlaylistDetailContent(
    playlist: Playlist,
    tracks: ImmutableList<AudioTrack>,
    onBackClick: () -> Unit,
    onTrackClick: (AudioTrack) -> Unit,
    onRemoveTrackClick: (AudioTrack) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Назад к плейлистам",
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${tracks.size} трек(ов)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (tracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Плейлист пуст. Нажмите +, чтобы добавить трек.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                items(
                    items = tracks,
                    key = { it.id },
                ) { track ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            TrackListItem(
                                track = track,
                                onClick = { onTrackClick(track) },
                            )
                        }
                        IconButton(onClick = { onRemoveTrackClick(track) }) {
                            Icon(
                                imageVector = Icons.Rounded.RemoveCircleOutline,
                                contentDescription = "Убрать из плейлиста",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(initialName) { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("Название плейлиста") },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text) },
                enabled = text.isNotBlank(),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        },
    )
}

@Composable
private fun SelectTrackForPlaylistDialog(
    playlist: Playlist,
    availableTracks: ImmutableList<AudioTrack>,
    onSelectTrack: (AudioTrack) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Добавить в «${playlist.name}»") },
        text = {
            if (availableTracks.isEmpty()) {
                Text(
                    text = "Библиотека пуста. Сначала просканируйте аудиофайлы.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                ) {
                    items(
                        items = availableTracks,
                        key = { it.id },
                    ) { track ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectTrack(track) }
                                .padding(vertical = 10.dp),
                        ) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${track.artist} • ${track.format}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть")
            }
        },
    )
}
