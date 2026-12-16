package com.haudio.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.haudio.core.designsystem.theme.HAudioShapeTokens
import com.haudio.core.model.AudioTrack

internal class LongPress850ViewConfiguration(
    private val delegate: ViewConfiguration,
) : ViewConfiguration by delegate {
    override val longPressTimeoutMillis: Long = 850L
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrackContextMenuSheet(
    track: AudioTrack,
    onDismiss: () -> Unit,
    onAnalyzeTrack: (AudioTrack) -> Unit,
    onEditTags: (AudioTrack) -> Unit,
    onShowSignalPath: (AudioTrack) -> Unit,
    onPlayNext: (AudioTrack) -> Unit,
    onAddToQueue: (AudioTrack) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
    onRemoveFromPlaylist: ((AudioTrack) -> Unit)? = null,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = HAudioShapeTokens.DialogSheet,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${track.artist} • ${formatBadgeText(track)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider()

            ContextMenuActionRow(
                icon = Icons.Rounded.GraphicEq,
                label = "Анализатор трека",
                onClick = {
                    onDismiss()
                    onAnalyzeTrack(track)
                },
            )
            ContextMenuActionRow(
                icon = Icons.Rounded.Edit,
                label = "Редактор тегов",
                onClick = {
                    onDismiss()
                    onEditTags(track)
                },
            )
            ContextMenuActionRow(
                icon = Icons.Rounded.Info,
                label = "Путь сигнала и свойства",
                onClick = {
                    onDismiss()
                    onShowSignalPath(track)
                },
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            ContextMenuActionRow(
                icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                label = "Воспроизвести следующим",
                onClick = {
                    onPlayNext(track)
                    onDismiss()
                },
            )
            ContextMenuActionRow(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                label = "Добавить в очередь",
                onClick = {
                    onAddToQueue(track)
                    onDismiss()
                },
            )
            ContextMenuActionRow(
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                label = "Добавить в плейлист",
                onClick = {
                    onDismiss()
                    onAddToPlaylist(track)
                },
            )

            if (onRemoveFromPlaylist != null) {
                ContextMenuActionRow(
                    icon = Icons.Rounded.RemoveCircleOutline,
                    label = "Удалить из плейлиста",
                    onClick = {
                        onRemoveFromPlaylist(track)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun ContextMenuActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
