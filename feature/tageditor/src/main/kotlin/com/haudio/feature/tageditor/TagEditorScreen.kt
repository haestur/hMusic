package com.haudio.feature.tageditor

import android.app.Activity
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import com.haudio.core.designsystem.components.HAudioGlassScaffold
import com.haudio.core.designsystem.components.HAudioGlassSurface
import com.haudio.core.designsystem.components.HAudioTopBar
import com.haudio.core.designsystem.components.haudioConstrainedContentWidth
import com.haudio.core.designsystem.theme.HAudioShapeTokens

@Composable
public fun TagEditorRoute(
    onBackClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: TagEditorViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                viewModel.onIntent(TagEditorUiIntent.ReplaceArtwork(bytes))
            }
        }
    }

    val writePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.onIntent(TagEditorUiIntent.WritePermissionGranted)
        } else {
            viewModel.onIntent(TagEditorUiIntent.WritePermissionDenied())
        }
    }

    LaunchedEffect(state.pendingWritePermissionSender) {
        val sender = state.pendingWritePermissionSender ?: return@LaunchedEffect
        writePermissionLauncher.launch(IntentSenderRequest.Builder(sender).build())
    }

    LaunchedEffect(state.lastSavedEpochMs) {
        if (state.lastSavedEpochMs > 0L) {
            runCatching {
                val loader = SingletonImageLoader.get(context)
                loader.memoryCache?.clear()
                state.targetTracks.forEach { t ->
                    listOfNotNull(t.uri, t.albumArtUri).distinct().forEach { key ->
                        loader.diskCache?.remove(key)
                    }
                }
            }
        }
    }

    TagEditorScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onPickArtworkClick = {
            imagePickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        },
        onBackClick = onBackClick,
        modifier = modifier,
    )
}

@Composable
public fun TagEditorScreen(
    state: TagEditorUiState,
    onIntent: (TagEditorUiIntent) -> Unit = {},
    onPickArtworkClick: () -> Unit = {},
    onBackClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    HAudioGlassScaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            HAudioTopBar(
                title = if (state.isBatchMode) {
                    "Пакетный редактор (${state.targetTracks.size})"
                } else {
                    "Редактор тегов"
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Назад",
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onIntent(TagEditorUiIntent.Save) },
                        enabled = !state.isSaving && !state.isLoading,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = "Сохранить теги",
                        )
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
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = innerPadding.calculateTopPadding() + 12.dp,
                    bottom = innerPadding.calculateBottomPadding() + 32.dp,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "artwork_card") {
                    ArtworkCard(
                        state = state,
                        onPickArtworkClick = onPickArtworkClick,
                        onRemoveArtworkClick = { onIntent(TagEditorUiIntent.RemoveArtwork) },
                        onCompressToggle = { onIntent(TagEditorUiIntent.SetCompressArtwork(it)) },
                    )
                }

                item(key = "metadata_card") {
                    HAudioGlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .haudioConstrainedContentWidth(),
                        shape = HAudioShapeTokens.SectionCard,
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = state.backendInfo,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            if (!state.isBatchMode) {
                                OutlinedTextField(
                                    value = state.title,
                                    onValueChange = { onIntent(TagEditorUiIntent.UpdateTitle(it)) },
                                    label = { Text("Название") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            OutlinedTextField(
                                value = state.artist,
                                onValueChange = { onIntent(TagEditorUiIntent.UpdateArtist(it)) },
                                label = { Text("Исполнитель") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            OutlinedTextField(
                                value = state.album,
                                onValueChange = { onIntent(TagEditorUiIntent.UpdateAlbum(it)) },
                                label = { Text("Альбом") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            OutlinedTextField(
                                value = state.albumArtist,
                                onValueChange = { onIntent(TagEditorUiIntent.UpdateAlbumArtist(it)) },
                                label = { Text("Исполнитель альбома") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedTextField(
                                    value = state.yearText,
                                    onValueChange = { onIntent(TagEditorUiIntent.UpdateYear(it)) },
                                    label = { Text("Год") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = state.genre,
                                    onValueChange = { onIntent(TagEditorUiIntent.UpdateGenre(it)) },
                                    label = { Text("Жанр") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1.6f),
                                )
                            }

                            if (!state.isBatchMode) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    OutlinedTextField(
                                        value = state.trackNumberText,
                                        onValueChange = { onIntent(TagEditorUiIntent.UpdateTrackNumber(it)) },
                                        label = { Text("№ трека") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedTextField(
                                        value = state.discNumberText,
                                        onValueChange = { onIntent(TagEditorUiIntent.UpdateDiscNumber(it)) },
                                        label = { Text("№ диска") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            } else {
                                OutlinedTextField(
                                    value = state.discNumberText,
                                    onValueChange = { onIntent(TagEditorUiIntent.UpdateDiscNumber(it)) },
                                    label = { Text("№ диска") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            OutlinedTextField(
                                value = state.comment,
                                onValueChange = { onIntent(TagEditorUiIntent.UpdateComment(it)) },
                                label = { Text("Комментарий") },
                                modifier = Modifier.fillMaxWidth(),
                            )

                            if (!state.isBatchMode) {
                                val hasLrcTimestamps = remember(state.lyrics) {
                                    Regex("""\[\d{2}:\d{2}(?:\.\d{2,3})?]""").containsMatchIn(state.lyrics)
                                }
                                OutlinedTextField(
                                    value = state.lyrics,
                                    onValueChange = { onIntent(TagEditorUiIntent.UpdateLyrics(it)) },
                                    label = {
                                        Text(
                                            if (hasLrcTimestamps) {
                                                "Текст песни (LRC синхронизация)"
                                            } else {
                                                "Текст песни (поддержка LRC)"
                                            },
                                        )
                                    },
                                    minLines = 4,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            state.saveResultMessage?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            Button(
                                onClick = { onIntent(TagEditorUiIntent.Save) },
                                enabled = !state.isSaving && state.targetTracks.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (state.isSaving) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(if (state.isSaving) "Атомарное сохранение..." else "Сохранить теги")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtworkCard(
    state: TagEditorUiState,
    onPickArtworkClick: () -> Unit,
    onRemoveArtworkClick: () -> Unit,
    onCompressToggle: (Boolean) -> Unit,
) {
    val previewBitmap = remember(state.artworkBytes) {
        val bytes = state.artworkBytes
        if (bytes != null && bytes.isNotEmpty()) {
            runCatching {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        } else {
            null
        }
    }

    HAudioGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .haudioConstrainedContentWidth(),
        shape = HAudioShapeTokens.SectionCard,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(HAudioShapeTokens.Artwork)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (previewBitmap != null) {
                        Image(
                            bitmap = previewBitmap,
                            contentDescription = "Обложка",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Обложка альбома",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = state.artworkInfo,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onPickArtworkClick,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Из галереи")
                }
                OutlinedButton(
                    onClick = onRemoveArtworkClick,
                    enabled = state.artworkBytes != null,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Удалить")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Сжимать обложку (до 1000 px JPEG)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = state.compressArtwork,
                    onCheckedChange = onCompressToggle,
                )
            }
        }
    }
}
