package com.haudio.feature.library

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.haudio.core.designsystem.components.HAudioGlassSurface
import com.haudio.core.designsystem.components.pressBounce
import com.haudio.core.model.AudioFolder
import com.haudio.core.model.AudioTrack

@Composable
public fun FoldersRoute(
    modifier: Modifier = Modifier,
    topContentPadding: PaddingValues = PaddingValues(),
    onAnalyzeTrack: (AudioTrack) -> Unit = {},
    onEditTags: (AudioTrack) -> Unit = {},
    onShowSignalPath: (AudioTrack) -> Unit = {},
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var trackForContextMenu by remember { mutableStateOf<AudioTrack?>(null) }
    var trackForPlaylistDialog by remember { mutableStateOf<AudioTrack?>(null) }

    val openDocumentTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            val readWriteGranted = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }.isSuccess
            if (!readWriteGranted) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
            val displayPath = extractSafDisplayPath(treeUri)
            val folderName = displayPath.substringAfterLast('/').ifBlank { "Папка SAF" }
            viewModel.onIntent(
                LibraryUiIntent.AddSafFolder(
                    uri = treeUri.toString(),
                    name = folderName,
                    displayPath = displayPath,
                ),
            )
        }
    }

    FoldersScreen(
        folders = state.folders,
        tracksForFolder = viewModel::tracksForFolder,
        onPlayTrack = { track, queue ->
            viewModel.onIntent(LibraryUiIntent.PlayTrack(track = track, queue = queue))
        },
        onLongPressTrack = { trackForContextMenu = it },
        onAddFolderClick = { openDocumentTreeLauncher.launch(null) },
        onRemoveSafFolder = { uri -> viewModel.onIntent(LibraryUiIntent.RemoveSafFolder(uri)) },
        topContentPadding = topContentPadding,
        modifier = modifier,
    )

    val contextTrack = trackForContextMenu
    if (contextTrack != null) {
        TrackContextMenuSheet(
            track = contextTrack,
            onDismiss = { trackForContextMenu = null },
            onAnalyzeTrack = onAnalyzeTrack,
            onEditTags = onEditTags,
            onShowSignalPath = onShowSignalPath,
            onPlayNext = { viewModel.onIntent(LibraryUiIntent.PlayNext(it)) },
            onAddToQueue = { viewModel.onIntent(LibraryUiIntent.AddToQueue(it)) },
            onAddToPlaylist = { trackForPlaylistDialog = it },
        )
    }

    val pendingTrack = trackForPlaylistDialog
    if (pendingTrack != null) {
        AddToPlaylistDialog(
            track = pendingTrack,
            playlists = state.playlists,
            onAddTrack = { playlistId ->
                viewModel.onIntent(LibraryUiIntent.AddTrackToPlaylist(playlistId, pendingTrack.id))
                trackForPlaylistDialog = null
            },
            onCreateAndAdd = { newName ->
                viewModel.onIntent(LibraryUiIntent.CreatePlaylist(newName))
                trackForPlaylistDialog = null
            },
            onDismiss = { trackForPlaylistDialog = null },
        )
    }
}

@Composable
public fun FoldersScreen(
    folders: List<AudioFolder>,
    tracksForFolder: (AudioFolder) -> List<AudioTrack>,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onAddFolderClick: () -> Unit,
    onRemoveSafFolder: (String) -> Unit,
    modifier: Modifier = Modifier,
    topContentPadding: PaddingValues = PaddingValues(),
    onLongPressTrack: (AudioTrack) -> Unit = {},
) {
    var expandedFolderId by remember { mutableStateOf<String?>(null) }
    val bottomOverlayPadding = topContentPadding.calculateBottomPadding()
    val listBottomPadding = bottomOverlayPadding + 88.dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (folders.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topContentPadding.calculateTopPadding(), bottom = listBottomPadding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Папки с музыкой не найдены",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Добавьте пользовательскую папку через SAF или выдайте доступ к MediaStore во вкладке «Библиотека».",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
                )
                Button(onClick = onAddFolderClick) {
                    Text("Выбрать папку (SAF)")
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topContentPadding.calculateTopPadding() + 12.dp,
                    bottom = listBottomPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(
                    items = folders,
                    key = { it.id },
                ) { folder ->
                    val expanded = expandedFolderId == folder.id
                    val folderTracks = remember(folder, expanded) {
                        if (expanded) tracksForFolder(folder) else emptyList()
                    }
                    FolderCardItem(
                        folder = folder,
                        expanded = expanded,
                        tracks = folderTracks,
                        onToggleExpand = {
                            expandedFolderId = if (expanded) null else folder.id
                        },
                        onTrackClick = { track -> onPlayTrack(track, folderTracks) },
                        onTrackLongClick = onLongPressTrack,
                        onRemoveClick = if (folder.isSafTree) {
                            { onRemoveSafFolder(folder.uri) }
                        } else {
                            null
                        },
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = onAddFolderClick,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = bottomOverlayPadding + 16.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CreateNewFolder,
                contentDescription = "Добавить папку (SAF)",
            )
        }
    }
}

@Composable
private fun FolderCardItem(
    folder: AudioFolder,
    expanded: Boolean,
    tracks: List<AudioTrack>,
    onToggleExpand: () -> Unit,
    onTrackClick: (AudioTrack) -> Unit,
    onTrackLongClick: (AudioTrack) -> Unit,
    onRemoveClick: (() -> Unit)?,
) {
    val interactionSource = remember { MutableInteractionSource() }
    HAudioGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .pressBounce(interactionSource, pressedScale = 0.985f),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onToggleExpand,
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (folder.isSafTree) Icons.Rounded.FolderSpecial else Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = if (folder.isSafTree) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = folder.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (folder.isSafTree) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = MaterialTheme.shapes.extraSmall,
                            ) {
                                Text(
                                    text = "SAF",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = "${folder.path} • ${folder.trackCount} трек(ов)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onRemoveClick != null) {
                    IconButton(onClick = onRemoveClick) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Убрать папку",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    tracks.forEach { track ->
                        TrackListItem(
                            track = track,
                            onClick = { onTrackClick(track) },
                            onLongClick = { onTrackLongClick(track) },
                        )
                    }
                }
            }
        }
    }
}

private fun extractSafDisplayPath(treeUri: Uri): String {
    val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
    val relative = docId.substringAfter(':', docId).trim('/')
    return if (relative.isBlank()) "/" else "/$relative"
}
