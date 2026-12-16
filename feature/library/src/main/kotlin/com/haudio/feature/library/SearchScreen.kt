package com.haudio.feature.library

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.haudio.core.designsystem.components.HAudioGlassScaffold
import com.haudio.core.designsystem.components.HAudioTopBarBottomHairline
import com.haudio.core.designsystem.components.liquidGlassTopBar
import com.haudio.core.designsystem.theme.LocalVisualStyle
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.VisualStyle

@Composable
public fun SearchRoute(
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onAnalyzeTrack: (AudioTrack) -> Unit = {},
    onEditTags: (AudioTrack) -> Unit = {},
    onShowSignalPath: (AudioTrack) -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SearchScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onBackClick = onBackClick,
        onAlbumClick = onAlbumClick,
        onAnalyzeTrack = onAnalyzeTrack,
        onEditTags = onEditTags,
        onShowSignalPath = onShowSignalPath,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun SearchScreen(
    state: SearchUiState,
    onIntent: (SearchUiIntent) -> Unit,
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onAnalyzeTrack: (AudioTrack) -> Unit = {},
    onEditTags: (AudioTrack) -> Unit = {},
    onShowSignalPath: (AudioTrack) -> Unit = {},
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val visualStyle = LocalVisualStyle.current
    var trackForPlaylistDialog by remember { mutableStateOf<AudioTrack?>(null) }
    var trackForContextMenu by remember { mutableStateOf<AudioTrack?>(null) }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    val topBarColors = if (visualStyle == VisualStyle.LIQUID_GLASS) {
        TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.onSurface,
        )
    } else {
        TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.onSurface,
        )
    }

    HAudioGlassScaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassTopBar(),
            ) {
                TopAppBar(
                    colors = topBarColors,
                    navigationIcon = {
                        IconButton(onClick = onBackClick) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Назад",
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    },
                    title = {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (state.query.isEmpty()) {
                                Text(
                                    text = "Поиск музыки...",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            BasicTextField(
                                value = state.query,
                                onValueChange = { onIntent(SearchUiIntent.UpdateQuery(it)) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = { keyboardController?.hide() },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester),
                            )
                        }
                    },
                    actions = {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = { onIntent(SearchUiIntent.ClearQuery) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Очистить запрос",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    },
                )
                HAudioTopBarBottomHairline(modifier = Modifier.align(Alignment.BottomCenter))
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SearchFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = state.filter == filter,
                        onClick = { onIntent(SearchUiIntent.SelectFilter(filter)) },
                        label = {
                            Text(
                                text = when (filter) {
                                    SearchFilter.ALL -> "Все"
                                    SearchFilter.TRACKS -> "Треки (${state.tracks.size})"
                                    SearchFilter.ALBUMS -> "Альбомы (${state.albums.size})"
                                    SearchFilter.ARTISTS -> "Исполнители (${state.artists.size})"
                                },
                            )
                        },
                    )
                }
            }

            if (state.isSearching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            val showTracks = state.filter == SearchFilter.ALL || state.filter == SearchFilter.TRACKS
            val showAlbums = state.filter == SearchFilter.ALL || state.filter == SearchFilter.ALBUMS
            val showArtists = state.filter == SearchFilter.ALL || state.filter == SearchFilter.ARTISTS

            val hasResults = (showTracks && state.tracks.isNotEmpty()) ||
                (showAlbums && state.albums.isNotEmpty()) ||
                (showArtists && state.artists.isNotEmpty())

            if (state.query.isBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = innerPadding.calculateBottomPadding())
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Введите название трека, альбома или исполнителя",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (!hasResults && !state.isSearching) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = innerPadding.calculateBottomPadding())
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Ничего не найдено по запросу «${state.query}»",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = 4.dp,
                        bottom = innerPadding.calculateBottomPadding() + 96.dp,
                    ),
                ) {
                    if (showTracks && state.tracks.isNotEmpty()) {
                        if (state.filter == SearchFilter.ALL) {
                            item(key = "header_tracks") {
                                SearchSectionHeader(title = "Треки")
                            }
                        }
                        items(
                            items = state.tracks,
                            key = { "track_${it.id}" },
                        ) { track ->
                            TrackListItem(
                                track = track,
                                onClick = { onIntent(SearchUiIntent.PlayTrack(track)) },
                                onLongClick = { trackForContextMenu = track },
                                onAddToPlaylistClick = { trackForPlaylistDialog = track },
                            )
                        }
                    }

                    if (showAlbums && state.albums.isNotEmpty()) {
                        if (state.filter == SearchFilter.ALL) {
                            item(key = "header_albums") {
                                SearchSectionHeader(title = "Альбомы")
                            }
                        }
                        items(
                            items = state.albums,
                            key = { "album_${it.id}" },
                        ) { album ->
                            AlbumListItem(
                                album = album,
                                onClick = { onAlbumClick(album.id) },
                            )
                        }
                    }

                    if (showArtists && state.artists.isNotEmpty()) {
                        if (state.filter == SearchFilter.ALL) {
                            item(key = "header_artists") {
                                SearchSectionHeader(title = "Исполнители")
                            }
                        }
                        items(
                            items = state.artists,
                            key = { "artist_${it.id}" },
                        ) { artist ->
                            ArtistListItem(
                                artist = artist,
                                onClick = { onIntent(SearchUiIntent.SelectArtist(artist)) },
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
                onIntent(SearchUiIntent.AddTrackToPlaylist(playlistId, pendingTrack.id))
                trackForPlaylistDialog = null
            },
            onCreateAndAdd = { newName ->
                onIntent(SearchUiIntent.CreatePlaylistAndAddTrack(newName, pendingTrack.id))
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
            onPlayNext = { onIntent(SearchUiIntent.PlayNext(it)) },
            onAddToQueue = { onIntent(SearchUiIntent.AddToQueue(it)) },
            onAddToPlaylist = { trackForPlaylistDialog = it },
        )
    }
}

@Composable
private fun SearchSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}
