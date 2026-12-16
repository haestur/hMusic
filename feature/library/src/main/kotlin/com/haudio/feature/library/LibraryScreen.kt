package com.haudio.feature.library

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.haudio.core.designsystem.components.HAudioGlassSurface
import com.haudio.core.designsystem.components.pressBounce
import com.haudio.core.designsystem.theme.HAudioShapeTokens
import com.haudio.core.model.Album
import com.haudio.core.model.Artist
import com.haudio.core.model.AudioFormatFormatter
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.LibraryScanState
import com.haudio.core.model.Playlist
import java.util.Locale

@Composable
public fun LibraryRoute(
    onAlbumClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    topContentPadding: PaddingValues = PaddingValues(),
    onAnalyzeTrack: (AudioTrack) -> Unit = {},
    onEditTags: (AudioTrack) -> Unit = {},
    onShowSignalPath: (AudioTrack) -> Unit = {},
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val requiredPermission = remember { requiredAudioReadPermission() }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onIntent(LibraryUiIntent.UpdatePermissionStatus(granted))
    }

    LaunchedEffect(context) {
        val granted = hasAudioReadPermission(context, requiredPermission)
        viewModel.onIntent(LibraryUiIntent.UpdatePermissionStatus(granted))
    }

    LibraryScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onRequestPermission = { permissionLauncher.launch(requiredPermission) },
        onAlbumClick = { album -> onAlbumClick(album.id) },
        topContentPadding = topContentPadding,
        onAnalyzeTrack = onAnalyzeTrack,
        onEditTags = onEditTags,
        onShowSignalPath = onShowSignalPath,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun LibraryScreen(
    state: LibraryUiState,
    onIntent: (LibraryUiIntent) -> Unit,
    onRequestPermission: () -> Unit,
    onAlbumClick: (Album) -> Unit,
    modifier: Modifier = Modifier,
    topContentPadding: PaddingValues = PaddingValues(),
    onAnalyzeTrack: (AudioTrack) -> Unit = {},
    onEditTags: (AudioTrack) -> Unit = {},
    onShowSignalPath: (AudioTrack) -> Unit = {},
) {
    var trackForPlaylistDialog by remember { mutableStateOf<AudioTrack?>(null) }
    var trackForContextMenu by remember { mutableStateOf<AudioTrack?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = topContentPadding.calculateTopPadding()),
    ) {
        if (state.scanState is LibraryScanState.Scanning) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
            Text(
                text = "Сканирование: найдено ${state.scanState.processedCount}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }

        if (!state.hasAudioPermission) {
            AudioPermissionCard(
                onRequestPermission = onRequestPermission,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        PrimaryTabRow(
            selectedTabIndex = state.subTab.ordinal,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.primary,
        ) {
            LibrarySubTab.entries.forEach { tab ->
                Tab(
                    selected = state.subTab == tab,
                    onClick = { onIntent(LibraryUiIntent.SelectSubTab(tab)) },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    text = {
                        Text(
                            text = when (tab) {
                                LibrarySubTab.TRACKS -> "Треки (${state.tracks.size})"
                                LibrarySubTab.ALBUMS -> "Альбомы (${state.albums.size})"
                                LibrarySubTab.ARTISTS -> "Исполнители (${state.artists.size})"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }

        val listBottomPadding = topContentPadding.calculateBottomPadding() + 16.dp

        when (state.subTab) {
            LibrarySubTab.TRACKS -> {
                if (state.tracks.isEmpty()) {
                    EmptyLibraryState(
                        message = if (state.searchQuery.isNotBlank()) {
                            "По запросу «${state.searchQuery}» ничего не найдено"
                        } else {
                            "В библиотеке пока нет треков. Нажмите обновление или добавьте папку во вкладке «Папки»."
                        },
                        bottomPadding = listBottomPadding,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = listBottomPadding),
                    ) {
                        items(
                            items = state.tracks,
                            key = { it.id },
                        ) { track ->
                            TrackListItem(
                                track = track,
                                onClick = {
                                    onIntent(LibraryUiIntent.PlayTrack(track = track, queue = state.tracks))
                                },
                                onLongClick = { trackForContextMenu = track },
                                onAddToPlaylistClick = { trackForPlaylistDialog = track },
                            )
                        }
                    }
                }
            }

            LibrarySubTab.ALBUMS -> {
                if (state.albums.isEmpty()) {
                    EmptyLibraryState(
                        message = "Альбомы не найдены",
                        bottomPadding = listBottomPadding,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = listBottomPadding),
                    ) {
                        items(
                            items = state.albums,
                            key = { it.id },
                        ) { album ->
                            AlbumListItem(
                                album = album,
                                onClick = { onAlbumClick(album) },
                            )
                        }
                    }
                }
            }

            LibrarySubTab.ARTISTS -> {
                if (state.artists.isEmpty()) {
                    EmptyLibraryState(
                        message = "Исполнители не найдены",
                        bottomPadding = listBottomPadding,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = listBottomPadding),
                    ) {
                        items(
                            items = state.artists,
                            key = { it.id },
                        ) { artist ->
                            ArtistListItem(
                                artist = artist,
                                onClick = {
                                    onIntent(LibraryUiIntent.UpdateSearchQuery(artist.name))
                                    onIntent(LibraryUiIntent.SelectSubTab(LibrarySubTab.TRACKS))
                                },
                            )
                        }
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
                onIntent(LibraryUiIntent.AddTrackToPlaylist(playlistId, pendingTrack.id))
                trackForPlaylistDialog = null
            },
            onCreateAndAdd = { newName ->
                onIntent(LibraryUiIntent.CreatePlaylist(newName))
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
            onPlayNext = { onIntent(LibraryUiIntent.PlayNext(it)) },
            onAddToQueue = { onIntent(LibraryUiIntent.AddToQueue(it)) },
            onAddToPlaylist = { trackForPlaylistDialog = it },
        )
    }
}

@Composable
private fun AudioPermissionCard(
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HAudioGlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        tintColor = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = "Нужен доступ к аудиофайлам",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Text(
                text = "Чтобы индексировать локальную медиатеку (FLAC, WAV, MP3, M4A, OGG, Opus) через MediaStore, разрешите чтение аудио.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Button(onClick = onRequestPermission) {
                Text("Выдать доступ")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
public fun TrackListItem(
    track: AudioTrack,
    onClick: () -> Unit,
    onAddToPlaylistClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val baseViewConfig = LocalViewConfiguration.current
    val longPressViewConfig = remember(baseViewConfig) {
        LongPress850ViewConfiguration(baseViewConfig)
    }
    CompositionLocalProvider(LocalViewConfiguration provides longPressViewConfig) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .clip(HAudioShapeTokens.ListRow)
                .pressBounce(interactionSource, pressedScale = 0.985f)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                    onLongClick = onLongClick?.let { callback ->
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            callback()
                        }
                    },
                )
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackArtwork(
                albumArtUri = track.albumArtUri,
                modifier = Modifier.size(52.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${track.artist} • ${track.album}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            if (onAddToPlaylistClick != null) {
                IconButton(onClick = onAddToPlaylistClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = "Добавить в плейлист",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
public fun TrackArtwork(
    albumArtUri: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(HAudioShapeTokens.Artwork)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!albumArtUri.isNullOrBlank()) {
            AsyncImage(
                model = albumArtUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
public fun FormatBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = HAudioShapeTokens.FormatBadge,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1,
        )
    }
}

@Composable
internal fun AlbumListItem(
    album: Album,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(HAudioShapeTokens.ListRow)
            .pressBounce(interactionSource, pressedScale = 0.985f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(HAudioShapeTokens.Artwork)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Album,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!album.albumArtUri.isNullOrBlank()) {
                AsyncImage(
                    model = album.albumArtUri,
                    contentDescription = album.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val yearPart = if (album.year > 0) " • ${album.year}" else ""
            Text(
                text = "${album.artist}$yearPart • ${album.trackCount} трек(ов)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun ArtistListItem(
    artist: Artist,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${artist.albumCount} альб. • ${artist.trackCount} трек(ов)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyLibraryState(
    message: String,
    bottomPadding: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = bottomPadding)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun AddToPlaylistDialog(
    track: AudioTrack,
    playlists: List<Playlist>,
    onAddTrack: (Long) -> Unit,
    onCreateAndAdd: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newPlaylistName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Добавить в плейлист") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (playlists.isEmpty()) {
                    Text(
                        text = "Плейлистов пока нет — создайте новый ниже.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    playlists.forEach { playlist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .clickable { onAddTrack(playlist.id) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = playlist.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${playlist.trackCount}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    singleLine = true,
                    label = { Text("Новый плейлист") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            if (newPlaylistName.isNotBlank()) {
                TextButton(onClick = { onCreateAndAdd(newPlaylistName) }) {
                    Text("Создать")
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Закрыть")
                }
            }
        },
        dismissButton = {
            if (newPlaylistName.isNotBlank()) {
                TextButton(onClick = onDismiss) {
                    Text("Отмена")
                }
            }
        },
    )
}

public fun formatBadgeText(track: AudioTrack): String =
    AudioFormatFormatter.formatTrackQualityBadge(track).ifBlank { "AUDIO" }

public fun formatDurationMs(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

private fun requiredAudioReadPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

private fun hasAudioReadPermission(
    context: Context,
    permission: String,
): Boolean = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
