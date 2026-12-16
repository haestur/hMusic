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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.haudio.core.designsystem.components.HAudioGlassScaffold
import com.haudio.core.designsystem.components.HAudioTopBar
import com.haudio.core.model.AudioTrack
import kotlinx.collections.immutable.ImmutableList

@Composable
public fun PlaylistDetailRoute(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    bottomOverlayPadding: Dp = 0.dp,
    onAnalyzeTrack: (AudioTrack) -> Unit = {},
    onEditTags: (AudioTrack) -> Unit = {},
    onShowSignalPath: (AudioTrack) -> Unit = {},
    viewModel: PlaylistDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PlaylistDetailScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onBackClick = onBackClick,
        bottomOverlayPadding = bottomOverlayPadding,
        onAnalyzeTrack = onAnalyzeTrack,
        onEditTags = onEditTags,
        onShowSignalPath = onShowSignalPath,
        modifier = modifier,
    )
}

@Composable
public fun PlaylistDetailScreen(
    state: PlaylistDetailUiState,
    onIntent: (PlaylistDetailUiIntent) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    bottomOverlayPadding: Dp = 0.dp,
    onAnalyzeTrack: (AudioTrack) -> Unit = {},
    onEditTags: (AudioTrack) -> Unit = {},
    onShowSignalPath: (AudioTrack) -> Unit = {},
) {
    var showAddTracksDialog by remember { mutableStateOf(false) }
    var trackForContextMenu by remember { mutableStateOf<AudioTrack?>(null) }

    HAudioGlassScaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            HAudioTopBar(
                title = state.playlist?.name ?: "Плейлист",
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Назад",
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddTracksDialog = true },
                modifier = Modifier.padding(bottom = bottomOverlayPadding),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Добавить треки",
                )
            }
        },
    ) { innerPadding ->
        if (state.tracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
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
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 12.dp,
                    bottom = innerPadding.calculateBottomPadding() + 120.dp,
                ),
            ) {
                item(key = "playlist_actions") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "${state.tracks.size} трек(ов) • ${formatDurationMs(state.playlist?.totalDurationMs ?: 0L)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Button(
                                onClick = { onIntent(PlaylistDetailUiIntent.PlayAll) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                            ) {
                                Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Воспроизвести")
                            }
                            FilledTonalButton(
                                onClick = { onIntent(PlaylistDetailUiIntent.ShuffleAll) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                            ) {
                                Icon(imageVector = Icons.Rounded.Shuffle, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Перемешать")
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }

                itemsIndexed(
                    items = state.tracks,
                    key = { _, track -> track.id },
                ) { index, track ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            TrackListItem(
                                track = track,
                                onClick = { onIntent(PlaylistDetailUiIntent.PlayTrack(index)) },
                                onLongClick = { trackForContextMenu = track },
                            )
                        }
                        IconButton(
                            onClick = { onIntent(PlaylistDetailUiIntent.RemoveTrack(track.id)) },
                        ) {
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

    if (showAddTracksDialog) {
        SelectTrackForPlaylistDialog(
            playlistName = state.playlist?.name ?: "плейлист",
            availableTracks = state.availableTracks,
            onSelectTrack = { track ->
                onIntent(PlaylistDetailUiIntent.AddTrack(track.id))
                showAddTracksDialog = false
            },
            onDismiss = { showAddTracksDialog = false },
        )
    }

    val contextTrack = trackForContextMenu
    if (contextTrack != null) {
        TrackContextMenuSheet(
            track = contextTrack,
            onDismiss = { trackForContextMenu = null },
            onAnalyzeTrack = onAnalyzeTrack,
            onEditTags = onEditTags,
            onShowSignalPath = onShowSignalPath,
            onPlayNext = { onIntent(PlaylistDetailUiIntent.PlayNext(it)) },
            onAddToQueue = { onIntent(PlaylistDetailUiIntent.AddToQueue(it)) },
            onAddToPlaylist = { showAddTracksDialog = true },
            onRemoveFromPlaylist = { onIntent(PlaylistDetailUiIntent.RemoveTrack(it.id)) },
        )
    }
}

@Composable
private fun SelectTrackForPlaylistDialog(
    playlistName: String,
    availableTracks: ImmutableList<AudioTrack>,
    onSelectTrack: (AudioTrack) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Добавить в «$playlistName»") },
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
