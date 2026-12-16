package com.haudio.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.haudio.core.designsystem.components.HAudioGlassSurface
import com.haudio.core.designsystem.components.computeAdaptiveGridColumns
import com.haudio.core.designsystem.components.liquidGlass
import com.haudio.core.designsystem.theme.HAudioShapeTokens
import com.haudio.core.designsystem.components.pressBounce
import com.haudio.core.designsystem.theme.LocalVisualStyle
import com.haudio.core.model.Playlist
import com.haudio.core.model.UserPreferences
import com.haudio.core.model.VisualStyle
import kotlinx.collections.immutable.ImmutableList

@Composable
public fun PlaylistsRoute(
    onPlaylistClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    topContentPadding: PaddingValues = PaddingValues(),
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    PlaylistsScreen(
        playlists = state.playlists,
        gridColumns = state.playlistGridColumns,
        onPlaylistClick = onPlaylistClick,
        onIntent = viewModel::onIntent,
        topContentPadding = topContentPadding,
        modifier = modifier,
    )
}

@Composable
public fun PlaylistsScreen(
    playlists: ImmutableList<Playlist>,
    gridColumns: Int,
    onPlaylistClick: (Long) -> Unit,
    onIntent: (LibraryUiIntent) -> Unit,
    modifier: Modifier = Modifier,
    topContentPadding: PaddingValues = PaddingValues(),
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var playlistToRename by remember { mutableStateOf<Playlist?>(null) }

    val safeColumns = gridColumns.coerceIn(
        UserPreferences.MIN_PLAYLIST_COLUMNS,
        UserPreferences.MAX_PLAYLIST_COLUMNS,
    )
    val bottomOverlayPadding = topContentPadding.calculateBottomPadding()
    val listBottomPadding = bottomOverlayPadding + 88.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val adaptiveColumns = computeAdaptiveGridColumns(
            availableWidth = maxWidth,
            baseColumns = safeColumns,
        )
        if (playlists.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topContentPadding.calculateTopPadding(), bottom = listBottomPadding)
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
            LazyVerticalGrid(
                columns = GridCells.Fixed(adaptiveColumns),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topContentPadding.calculateTopPadding() + 12.dp,
                    bottom = listBottomPadding,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(
                    items = playlists,
                    key = { it.id },
                ) { playlist ->
                    PlaylistGridTile(
                        playlist = playlist,
                        onClick = { onPlaylistClick(playlist.id) },
                        onRenameClick = { playlistToRename = playlist },
                        onDeleteClick = { onIntent(LibraryUiIntent.DeletePlaylist(playlist.id)) },
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateDialog = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = bottomOverlayPadding + 16.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Создать плейлист",
            )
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
}

@Composable
private fun PlaylistGridTile(
    playlist: Playlist,
    onClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val visualStyle = LocalVisualStyle.current

    HAudioGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .pressBounce(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = if (visualStyle == VisualStyle.LIQUID_GLASS) RoundedCornerShape(22.dp) else HAudioShapeTokens.SectionCard,
    ) {
        if (visualStyle == VisualStyle.LIQUID_GLASS) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            ) {
                PlaylistArtworkMosaic(
                    artworkUris = playlist.artworkUris,
                    modifier = Modifier.fillMaxSize(),
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .liquidGlass(
                            shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp),
                            blurRadius = 24.dp,
                        )
                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlaylistTileMeta(
                        playlist = playlist,
                        modifier = Modifier.weight(1f),
                    )
                    PlaylistTileMenu(
                        expanded = menuExpanded,
                        onExpandChange = { menuExpanded = it },
                        onRenameClick = onRenameClick,
                        onDeleteClick = onDeleteClick,
                    )
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                PlaylistArtworkMosaic(
                    artworkUris = playlist.artworkUris,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlaylistTileMeta(
                        playlist = playlist,
                        modifier = Modifier.weight(1f),
                    )
                    PlaylistTileMenu(
                        expanded = menuExpanded,
                        onExpandChange = { menuExpanded = it },
                        onRenameClick = onRenameClick,
                        onDeleteClick = onDeleteClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistArtworkMosaic(
    artworkUris: List<String>,
    modifier: Modifier = Modifier,
) {
    when {
        artworkUris.size >= 4 -> {
            Column(modifier = modifier) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    AsyncImage(
                        model = artworkUris[0],
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    AsyncImage(
                        model = artworkUris[1],
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    AsyncImage(
                        model = artworkUris[2],
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    AsyncImage(
                        model = artworkUris[3],
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }

        artworkUris.isNotEmpty() -> {
            AsyncImage(
                model = artworkUris.first(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier,
            )
        }

        else -> {
            Box(
                modifier = modifier.background(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.tertiaryContainer,
                        ),
                    ),
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun PlaylistTileMeta(
    playlist: Playlist,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${playlist.trackCount} тр. • ${formatDurationMs(playlist.totalDurationMs)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PlaylistTileMenu(
    expanded: Boolean,
    onExpandChange: (Boolean) -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    Box {
        IconButton(
            onClick = { onExpandChange(true) },
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "Действия с плейлистом",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandChange(false) },
        ) {
            DropdownMenuItem(
                text = { Text("Переименовать") },
                onClick = {
                    onExpandChange(false)
                    onRenameClick()
                },
            )
            DropdownMenuItem(
                text = { Text("Удалить") },
                onClick = {
                    onExpandChange(false)
                    onDeleteClick()
                },
            )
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
