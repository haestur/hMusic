package com.haudio.feature.player

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.haudio.core.designsystem.components.HAudioGlassSurface
import com.haudio.core.designsystem.components.computeAdaptiveSpec
import com.haudio.core.designsystem.components.pressBounce
import com.haudio.core.designsystem.theme.HAudioShapeTokens
import com.haudio.core.designsystem.theme.LocalVisualStyle
import com.haudio.core.model.AudioFormatFormatter
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.PlaybackState
import com.haudio.core.model.RepeatMode
import com.haudio.core.model.SleepTimerState
import com.haudio.core.model.VisualStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
public fun PlayerRoute(
    onCollapseClick: () -> Unit,
    modifier: Modifier = Modifier,
    onEqualizerClick: () -> Unit = {},
    onSignalPathClick: (AudioTrack) -> Unit = {},
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PlayerScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onCollapseClick = onCollapseClick,
        onEqualizerClick = onEqualizerClick,
        onSignalPathClick = onSignalPathClick,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun PlayerScreen(
    state: PlayerUiState,
    onIntent: (PlayerUiIntent) -> Unit,
    onCollapseClick: () -> Unit,
    modifier: Modifier = Modifier,
    onEqualizerClick: () -> Unit = {},
    onSignalPathClick: (AudioTrack) -> Unit = {},
) {
    val playback = state.playbackState
    val track = playback.currentTrack
    val defaultAccent = MaterialTheme.colorScheme.primaryContainer
    var extractedColor by remember(track?.id, track?.coverVersion) { mutableStateOf(defaultAccent) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    val animatedAccent by animateColorAsState(
        targetValue = extractedColor,
        animationSpec = tween(durationMillis = 600),
        label = "playerAccentColor",
    )

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(track?.albumArtUri) {
        if (track?.albumArtUri.isNullOrBlank()) {
            extractedColor = defaultAccent
        }
    }

    val backgroundBrush = Brush.verticalGradient(
        colors = listOf(
            animatedAccent.copy(alpha = 0.55f),
            MaterialTheme.colorScheme.surface,
            MaterialTheme.colorScheme.background,
        ),
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onCollapseClick) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Свернуть плеер",
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { showSleepTimerSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = "Таймер сна",
                        tint = if (state.sleepTimerState.isActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            LocalContentColor.current
                        },
                    )
                }
                IconButton(onClick = onEqualizerClick) {
                    Icon(
                        imageVector = Icons.Rounded.Equalizer,
                        contentDescription = "Эквалайзер и DSP",
                    )
                }
                IconButton(onClick = { onIntent(PlayerUiIntent.SetQueueSheetVisible(true)) }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = "Очередь воспроизведения",
                    )
                }
            }
        }

        if (track == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Выберите трек в библиотеке, чтобы начать воспроизведение",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .windowInsetsPadding(WindowInsets.displayCutout),
            ) {
                val adaptiveSpec = computeAdaptiveSpec(
                    maxWidth = maxWidth,
                    maxHeight = maxHeight,
                )
                val artworkSizeLimit = (maxHeight * 0.72f).coerceIn(140.dp, 340.dp)

                if (adaptiveSpec.useTwoPanePlayer) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(0.44f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(artworkSizeLimit)
                                    .shadow(elevation = 16.dp, shape = RoundedCornerShape(24.dp))
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    modifier = Modifier.size(64.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (!track.albumArtUri.isNullOrBlank()) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(track.albumArtUri)
                                            .memoryCacheKey("${track.albumArtUri}_${track.coverVersion}")
                                            .diskCacheKey("${track.albumArtUri}_${track.coverVersion}")
                                            .allowHardware(false)
                                            .build(),
                                        contentDescription = track.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                        onSuccess = { success ->
                                            coroutineScope.launch {
                                                val color = extractPaletteColor(
                                                    bitmap = success.result.image.toBitmap(),
                                                    fallback = defaultAccent,
                                                )
                                                extractedColor = color
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.weight(0.56f),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${track.artist} • ${track.album}",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp),
                            )

                            val qualityText = buildFullQualityBadge(track)
                            if (qualityText.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Surface(
                                    onClick = { onSignalPathClick(track) },
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                                    shape = HAudioShapeTokens.FormatBadge,
                                ) {
                                    Text(
                                        text = qualityText,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            PlayerSeekBar(
                                positionMs = playback.positionMs,
                                durationMs = playback.durationMs.takeIf { it > 0L } ?: track.durationMs,
                                onSeekTo = { position -> onIntent(PlayerUiIntent.SeekTo(position)) },
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            PlayerTransportControls(
                                playbackState = playback,
                                onIntent = onIntent,
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Spacer(modifier = Modifier.weight(0.4f))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.86f)
                                .aspectRatio(1f)
                                .align(Alignment.CenterHorizontally)
                                .shadow(elevation = 16.dp, shape = RoundedCornerShape(28.dp))
                                .clip(RoundedCornerShape(28.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                modifier = Modifier.size(72.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!track.albumArtUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(track.albumArtUri)
                                        .memoryCacheKey("${track.albumArtUri}_${track.coverVersion}")
                                        .diskCacheKey("${track.albumArtUri}_${track.coverVersion}")
                                        .allowHardware(false)
                                        .build(),
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                    onSuccess = { success ->
                                        coroutineScope.launch {
                                            val color = extractPaletteColor(
                                                bitmap = success.result.image.toBitmap(),
                                                fallback = defaultAccent,
                                            )
                                            extractedColor = color
                                        }
                                    },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.weight(0.5f))

                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${track.artist} • ${track.album}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp),
                        )

                        val qualityText = buildFullQualityBadge(track)
                        if (qualityText.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                onClick = { onSignalPathClick(track) },
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                                shape = HAudioShapeTokens.FormatBadge,
                            ) {
                                Text(
                                    text = qualityText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        PlayerSeekBar(
                            positionMs = playback.positionMs,
                            durationMs = playback.durationMs.takeIf { it > 0L } ?: track.durationMs,
                            onSeekTo = { position -> onIntent(PlayerUiIntent.SeekTo(position)) },
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        PlayerTransportControls(
                            playbackState = playback,
                            onIntent = onIntent,
                        )

                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }
        }
    }

    if (state.showQueueSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { onIntent(PlayerUiIntent.SetQueueSheetVisible(false)) },
            sheetState = sheetState,
            shape = HAudioShapeTokens.DialogSheet,
        ) {
            QueueBottomSheetContent(
                queue = playback.queue,
                currentIndex = playback.currentIndex,
                onItemClick = { index -> onIntent(PlayerUiIntent.PlayFromQueueIndex(index)) },
                onRemoveClick = { index -> onIntent(PlayerUiIntent.RemoveFromQueue(index)) },
            )
        }
    }

    if (showSleepTimerSheet) {
        val sleepSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSleepTimerSheet = false },
            sheetState = sleepSheetState,
            shape = HAudioShapeTokens.DialogSheet,
        ) {
            SleepTimerBottomSheetContent(
                sleepTimerState = state.sleepTimerState,
                onSelectMinutes = { minutes ->
                    onIntent(PlayerUiIntent.SetSleepTimer(minutes * 60_000L))
                    showSleepTimerSheet = false
                },
                onSelectEndOfTrack = {
                    onIntent(PlayerUiIntent.SetSleepAfterCurrentTrack(true))
                    showSleepTimerSheet = false
                },
                onCancelTimer = {
                    onIntent(PlayerUiIntent.SetSleepTimer(null))
                    showSleepTimerSheet = false
                },
            )
        }
    }
}

@Composable
private fun SleepTimerBottomSheetContent(
    sleepTimerState: SleepTimerState,
    onSelectMinutes: (Int) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onCancelTimer: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Таймер сна",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        val statusLabel = when {
            sleepTimerState.stopAfterCurrentTrack -> "Пауза после завершения текущего трека"
            sleepTimerState.remainingMs > 0L -> "Осталось: ${formatPlaybackTime(sleepTimerState.remainingMs)}"
            else -> "Таймер отключен"
        }
        Text(
            text = statusLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = if (sleepTimerState.isActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Spacer(modifier = Modifier.height(4.dp))
        listOf(15, 30, 45, 60).forEach { minutes ->
            Surface(
                onClick = { onSelectMinutes(minutes) },
                shape = HAudioShapeTokens.ListRow,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "$minutes минут",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
        }
        Surface(
            onClick = onSelectEndOfTrack,
            shape = HAudioShapeTokens.ListRow,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "После текущего трека",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            )
        }
        if (sleepTimerState.isActive) {
            Surface(
                onClick = onCancelTimer,
                shape = HAudioShapeTokens.ListRow,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Выключить таймер",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
        }
    }
}

@Composable
private fun PlayerSeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val currentFraction = if (isDragging) {
        dragFraction
    } else {
        (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    }

    val displayedPosition = if (isDragging) {
        (dragFraction * safeDuration).toLong()
    } else {
        positionMs
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = currentFraction,
            onValueChange = { fraction ->
                isDragging = true
                dragFraction = fraction
            },
            onValueChangeFinished = {
                isDragging = false
                onSeekTo((dragFraction * safeDuration).toLong())
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatPlaybackTime(displayedPosition),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatPlaybackTime(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PlayerTransportControls(
    playbackState: PlaybackState,
    onIntent: (PlayerUiIntent) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onIntent(PlayerUiIntent.ToggleShuffle) }) {
            Icon(
                imageVector = Icons.Rounded.Shuffle,
                contentDescription = "Перемешать",
                tint = if (playbackState.shuffleEnabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }

        IconButton(
            onClick = { onIntent(PlayerUiIntent.SkipPrevious) },
            modifier = Modifier.size(52.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipPrevious,
                contentDescription = "Предыдущий трек",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(34.dp),
            )
        }

        FilledIconButton(
            onClick = { onIntent(PlayerUiIntent.TogglePlayPause) },
            modifier = Modifier.size(72.dp),
            shape = CircleShape,
        ) {
            Icon(
                imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playbackState.isPlaying) "Пауза" else "Воспроизвести",
                modifier = Modifier.size(38.dp),
            )
        }

        IconButton(
            onClick = { onIntent(PlayerUiIntent.SkipNext) },
            modifier = Modifier.size(52.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = "Следующий трек",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(34.dp),
            )
        }

        IconButton(onClick = { onIntent(PlayerUiIntent.CycleRepeatMode) }) {
            val icon = when (playbackState.repeatMode) {
                RepeatMode.ONE -> Icons.Rounded.RepeatOne
                else -> Icons.Rounded.Repeat
            }
            val tint = if (playbackState.repeatMode == RepeatMode.OFF) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.primary
            }
            Icon(
                imageVector = icon,
                contentDescription = "Повтор",
                tint = tint,
            )
        }
    }
}

@Composable
private fun QueueBottomSheetContent(
    queue: List<AudioTrack>,
    currentIndex: Int,
    onItemClick: (Int) -> Unit,
    onRemoveClick: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
    ) {
        Text(
            text = "Очередь воспроизведения (${queue.size})",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            itemsIndexed(
                items = queue,
                key = { idx, item -> "${idx}_${item.id}" },
            ) { index, track ->
                val isActive = index == currentIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isActive) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            } else {
                                Color.Transparent
                            },
                        )
                        .clickable { onItemClick(index) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isActive) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${track.artist} • ${formatPlaybackTime(track.durationMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { onRemoveClick(index) }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Удалить из очереди",
                        )
                    }
                }
            }
        }
    }
}

@Composable
public fun MiniPlayerBar(
    playbackState: PlaybackState,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onExpandPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = playbackState.currentTrack ?: return
    val visualStyle = LocalVisualStyle.current
    val isGlass = visualStyle == VisualStyle.LIQUID_GLASS
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val defaultTint = MaterialTheme.colorScheme.surfaceContainerHigh
    var extractedArtworkColor by remember(track.id, track.coverVersion) { mutableStateOf<Color?>(null) }
    val effectiveGlassTint = extractedArtworkColor?.let { lerp(defaultTint, it, 0.30f) } ?: defaultTint

    val shape = if (isGlass) RoundedCornerShape(24.dp) else HAudioShapeTokens.MiniPlayer
    val outerModifier = if (isGlass) {
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    } else {
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    }

    val interactionSource = remember { MutableInteractionSource() }
    val duration = playbackState.durationMs.takeIf { it > 0L } ?: track.durationMs.coerceAtLeast(1L)
    val progress = (playbackState.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)

    HAudioGlassSurface(
        modifier = outerModifier
            .pressBounce(interactionSource, pressedScale = 0.985f)
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, dragAmount ->
                    if (dragAmount < -18f) {
                        onExpandPlayer()
                    }
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onExpandPlayer,
            ),
        shape = shape,
        tintColor = if (isGlass) effectiveGlassTint else MaterialTheme.colorScheme.surfaceContainerHigh,
        enableBackdropBlur = true,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(HAudioShapeTokens.Artwork)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!track.albumArtUri.isNullOrBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(track.albumArtUri)
                                .memoryCacheKey("${track.albumArtUri}_${track.coverVersion}")
                                .diskCacheKey("${track.albumArtUri}_${track.coverVersion}")
                                .allowHardware(false)
                                .build(),
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            onSuccess = { success ->
                                scope.launch {
                                    extractedArtworkColor = extractPaletteColor(
                                        bitmap = success.result.image.toBitmap(),
                                        fallback = defaultTint,
                                    )
                                }
                            },
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val formatSuffix = track.format.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                    Text(
                        text = "${track.artist}$formatSuffix",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onTogglePlayPause) {
                    Icon(
                        imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playbackState.isPlaying) "Пауза" else "Воспроизвести",
                        tint = LocalContentColor.current,
                    )
                }
                IconButton(onClick = onSkipNext) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Следующий трек",
                        tint = LocalContentColor.current,
                    )
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }
    }
}

private suspend fun extractPaletteColor(
    bitmap: Bitmap,
    fallback: Color,
): Color = withContext(Dispatchers.Default) {
    val palette = Palette.from(bitmap).generate()
    val rgb = palette.darkVibrantSwatch?.rgb
        ?: palette.vibrantSwatch?.rgb
        ?: palette.mutedSwatch?.rgb
        ?: palette.dominantSwatch?.rgb
    if (rgb != null) Color(rgb) else fallback
}

private fun buildFullQualityBadge(track: AudioTrack): String =
    AudioFormatFormatter.formatTrackQualityBadge(track = track, includeBitrate = true)

public fun formatPlaybackTime(durationMs: Long): String {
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
