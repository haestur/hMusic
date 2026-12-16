package com.haudio.feature.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.haudio.core.designsystem.components.HAudioGlassScaffold
import com.haudio.core.designsystem.components.HAudioTopBar
import com.haudio.core.designsystem.theme.HAudioShapeTokens
import com.haudio.core.model.Album
import com.haudio.core.model.AudioTrack

@Composable
public fun AlbumDetailRoute(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    onAnalyzeTrack: (AudioTrack) -> Unit = {},
    onEditTags: (AudioTrack) -> Unit = {},
    onShowSignalPath: (AudioTrack) -> Unit = {},
    onBatchEditTagsClick: (String) -> Unit = {},
    viewModel: AlbumDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AlbumDetailScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onBackClick = onBackClick,
        onAnalyzeTrack = onAnalyzeTrack,
        onEditTags = onEditTags,
        onShowSignalPath = onShowSignalPath,
        onBatchEditTagsClick = onBatchEditTagsClick,
        modifier = modifier,
    )
}

@Composable
public fun AlbumDetailScreen(
    state: AlbumDetailUiState,
    onIntent: (AlbumDetailUiIntent) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    onAnalyzeTrack: (AudioTrack) -> Unit = {},
    onEditTags: (AudioTrack) -> Unit = {},
    onShowSignalPath: (AudioTrack) -> Unit = {},
    onBatchEditTagsClick: (String) -> Unit = {},
) {
    var trackForPlaylistDialog by remember { mutableStateOf<AudioTrack?>(null) }
    var trackForContextMenu by remember { mutableStateOf<AudioTrack?>(null) }

    HAudioGlassScaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            HAudioTopBar(
                title = state.album?.title ?: "Альбом",
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Назад",
                        )
                    }
                },
                actions = {
                    val albumId = state.album?.id
                    if (!albumId.isNullOrBlank()) {
                        IconButton(onClick = { onBatchEditTagsClick(albumId) }) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Пакетное редактирование тегов альбома",
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else if (state.album == null || state.tracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Треки альбома не найдены",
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
                item(key = "album_header") {
                    AlbumDetailHeader(
                        album = state.album,
                        qualitySummary = state.qualitySummary,
                        onPlayAll = { onIntent(AlbumDetailUiIntent.PlayAlbum) },
                        onShuffleAll = { onIntent(AlbumDetailUiIntent.ShuffleAlbum) },
                    )
                }

                itemsIndexed(
                    items = state.tracks,
                    key = { _, track -> track.id },
                ) { index, track ->
                    AlbumTrackRow(
                        track = track,
                        fallbackNumber = index + 1,
                        onClick = { onIntent(AlbumDetailUiIntent.PlayTrack(index)) },
                        onLongClick = { trackForContextMenu = track },
                        onAddToPlaylistClick = { trackForPlaylistDialog = track },
                    )
                    if (index < state.tracks.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        )
                    }
                }
            }
        }
    }

    val pendingTrack = trackForPlaylistDialog
    if (pendingTrack != null) {
        AddToPlaylistDialog(
            track = pendingTrack,
            playlists = state.playlists,
            onAddTrack = { playlistId ->
                onIntent(AlbumDetailUiIntent.AddTrackToPlaylist(playlistId, pendingTrack.id))
                trackForPlaylistDialog = null
            },
            onCreateAndAdd = { newName ->
                onIntent(AlbumDetailUiIntent.CreatePlaylistAndAddTrack(newName, pendingTrack.id))
                trackForPlaylistDialog = null
            },
            onDismiss = { trackForPlaylistDialog = null },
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
            onPlayNext = { onIntent(AlbumDetailUiIntent.PlayNext(it)) },
            onAddToQueue = { onIntent(AlbumDetailUiIntent.AddToQueue(it)) },
            onAddToPlaylist = { trackForPlaylistDialog = it },
        )
    }
}

@Composable
private fun AlbumDetailHeader(
    album: Album,
    qualitySummary: String,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TrackArtwork(
            albumArtUri = album.albumArtUri,
            modifier = Modifier
                .size(196.dp)
                .clip(HAudioShapeTokens.SectionCard),
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = album.title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Text(
            text = album.artist,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )

        val yearPart = if (album.year > 0) "${album.year} • " else ""
        Text(
            text = "$yearPart${album.trackCount} трек(ов) • ${formatDurationMs(album.totalDurationMs)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )

        if (qualitySummary.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            FormatBadge(text = qualitySummary)
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = onPlayAll,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Воспроизвести")
            }

            FilledTonalButton(
                onClick = onShuffleAll,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Перемешать")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumTrackRow(
    track: AudioTrack,
    fallbackNumber: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onAddToPlaylistClick: () -> Unit,
) {
    val displayNumber = if (track.trackNumber > 0) track.trackNumber else fallbackNumber
    val haptic = LocalHapticFeedback.current
    val baseConfig = LocalViewConfiguration.current
    val longPressConfig = remember(baseConfig) { LongPress850ViewConfiguration(baseConfig) }
    CompositionLocalProvider(LocalViewConfiguration provides longPressConfig) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .clip(HAudioShapeTokens.ListRow)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick()
                    },
                )
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        Text(
            text = displayNumber.toString(),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(32.dp),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FormatBadge(text = formatBadgeText(track))
                Text(
                    text = formatDurationMs(track.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        IconButton(onClick = onAddToPlaylistClick) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                contentDescription = "Добавить в плейлист",
            )
        }
    }
    }
}
