package com.haudio.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.haudio.core.designsystem.components.HAudioGlassSurface
import com.haudio.core.designsystem.components.haudioConstrainedContentWidth
import com.haudio.core.designsystem.theme.HAudioShapeTokens
import com.haudio.core.network.NetworkSourceConfig
import com.haudio.core.network.NetworkSourceType
import com.haudio.core.network.RadioStation
import com.haudio.core.network.RemoteFileEntry

@Composable
public fun SourcesRoute(
    modifier: Modifier = Modifier,
    topContentPadding: PaddingValues = PaddingValues(),
    viewModel: SourcesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SourcesScreen(
        state = state,
        onIntent = viewModel::onIntent,
        topContentPadding = topContentPadding,
        modifier = modifier,
    )
}

@Composable
public fun SourcesScreen(
    state: SourcesUiState,
    onIntent: (SourcesUiIntent) -> Unit,
    modifier: Modifier = Modifier,
    topContentPadding: PaddingValues = PaddingValues(),
) {
    var showNetworkDialog by remember { mutableStateOf(false) }
    var showRadioDialog by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topContentPadding.calculateTopPadding()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .haudioConstrainedContentWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .height(IntrinsicSize.Min),
            ) {
                SegmentedButton(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    selected = state.activeTab == SourcesTab.NETWORK_DRIVES,
                    onClick = { onIntent(SourcesUiIntent.SelectTab(SourcesTab.NETWORK_DRIVES)) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = {},
                ) {
                    Text(
                        text = "SMB / WebDAV",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                SegmentedButton(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    selected = state.activeTab == SourcesTab.RADIO,
                    onClick = { onIntent(SourcesUiIntent.SelectTab(SourcesTab.RADIO)) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = {},
                ) {
                    Text(
                        text = "Радио",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            state.statusMessage?.let { msg ->
                Surface(
                    shape = HAudioShapeTokens.ListRow,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .haudioConstrainedContentWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { onIntent(SourcesUiIntent.ClearStatusMessage) },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Закрыть уведомление",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }

            when (state.activeTab) {
                SourcesTab.NETWORK_DRIVES -> {
                    val activeSource = state.activeSource
                    if (activeSource != null) {
                        RemoteBrowserSection(
                            source = activeSource,
                            relativePath = state.currentRelativePath,
                            entries = state.remoteEntries,
                            isBrowsing = state.isBrowsing,
                            bottomPadding = topContentPadding.calculateBottomPadding(),
                            onNavigateUp = { onIntent(SourcesUiIntent.NavigateUpDirectory) },
                            onCloseBrowser = { onIntent(SourcesUiIntent.CloseBrowser) },
                            onDirectoryClick = { onIntent(SourcesUiIntent.OpenDirectory(it)) },
                            onFileClick = { onIntent(SourcesUiIntent.PlayRemoteFile(it)) },
                        )
                    } else {
                        NetworkSourcesList(
                            sources = state.networkSources,
                            bottomPadding = topContentPadding.calculateBottomPadding(),
                            onOpenSource = { onIntent(SourcesUiIntent.OpenNetworkSource(it)) },
                            onDeleteSource = { onIntent(SourcesUiIntent.DeleteNetworkSource(it.id)) },
                        )
                    }
                }

                SourcesTab.RADIO -> {
                    RadioStationsList(
                        stations = state.radioStations,
                        icyMetadata = state.icyMetadata,
                        bottomPadding = topContentPadding.calculateBottomPadding(),
                        onPlayStation = { onIntent(SourcesUiIntent.PlayRadioStation(it)) },
                        onDeleteStation = { onIntent(SourcesUiIntent.DeleteRadioStation(it.id)) },
                    )
                }
            }
        }

        if (state.activeTab != SourcesTab.NETWORK_DRIVES || state.activeSource == null) {
            FloatingActionButton(
                onClick = {
                    if (state.activeTab == SourcesTab.NETWORK_DRIVES) {
                        showNetworkDialog = true
                    } else {
                        showRadioDialog = true
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = 20.dp,
                        bottom = topContentPadding.calculateBottomPadding() + 16.dp,
                    ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = if (state.activeTab == SourcesTab.NETWORK_DRIVES) {
                        "Добавить SMB или WebDAV сервер"
                    } else {
                        "Добавить радиостанцию"
                    },
                )
            }
        }
    }

    if (showNetworkDialog) {
        AddNetworkSourceDialog(
            onDismiss = { showNetworkDialog = false },
            onSave = { config, password ->
                onIntent(SourcesUiIntent.SaveNetworkSource(config, password))
                showNetworkDialog = false
            },
        )
    }

    if (showRadioDialog) {
        AddRadioStationDialog(
            onDismiss = { showRadioDialog = false },
            onSave = { station ->
                onIntent(SourcesUiIntent.SaveRadioStation(station))
                showRadioDialog = false
            },
        )
    }
}

@Composable
private fun NetworkSourcesList(
    sources: List<NetworkSourceConfig>,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onOpenSource: (NetworkSourceConfig) -> Unit,
    onDeleteSource: (NetworkSourceConfig) -> Unit,
) {
    if (sources.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 32.dp)
                .padding(bottom = bottomPadding),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Dns,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    text = "Нет подключенных серверов",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Нажмите + чтобы подключить NAS или медиапапку по SMB2/3 или WebDAV.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 6.dp,
                bottom = bottomPadding + 88.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(sources, key = { it.id }) { source ->
                HAudioGlassSurface(
                    shape = HAudioShapeTokens.SectionCard,
                    modifier = Modifier
                        .haudioConstrainedContentWidth()
                        .clip(HAudioShapeTokens.SectionCard)
                        .clickable { onOpenSource(source) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = source.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${source.type.name} • ${source.host}:${source.port}/${source.shareOrBasePath}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onDeleteSource(source) }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Удалить источник",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteBrowserSection(
    source: NetworkSourceConfig,
    relativePath: String,
    entries: List<RemoteFileEntry>,
    isBrowsing: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onNavigateUp: () -> Unit,
    onCloseBrowser: () -> Unit,
    onDirectoryClick: (String) -> Unit,
    onFileClick: (RemoteFileEntry) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier
                .haudioConstrainedContentWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onNavigateUp) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Вверх",
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "/${relativePath.trimStart('/')}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onCloseBrowser) {
                Text("К серверам")
            }
        }

        if (isBrowsing) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else if (entries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Папка пуста или не содержит аудиофайлов",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = bottomPadding + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(entries, key = { it.remoteUri }) { entry ->
                    Surface(
                        shape = HAudioShapeTokens.ListRow,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .haudioConstrainedContentWidth()
                            .clip(HAudioShapeTokens.ListRow)
                            .clickable {
                                if (entry.isDirectory) {
                                    onDirectoryClick(entry.relativePath)
                                } else {
                                    onFileClick(entry)
                                }
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (entry.isDirectory) {
                                    Icons.Rounded.Folder
                                } else {
                                    Icons.Rounded.AudioFile
                                },
                                contentDescription = null,
                                tint = if (entry.isDirectory) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!entry.isDirectory && entry.sizeBytes > 0L) {
                                    val mb = entry.sizeBytes / (1024.0 * 1024.0)
                                    Text(
                                        text = String.format(java.util.Locale.US, "%.1f MB", mb),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RadioStationsList(
    stations: List<RadioStation>,
    icyMetadata: com.haudio.core.network.IcyMetadata?,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onPlayStation: (RadioStation) -> Unit,
    onDeleteStation: (RadioStation) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 6.dp,
            bottom = bottomPadding + 88.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icyMetadata != null) {
            item(key = "icy_banner") {
                HAudioGlassSurface(
                    shape = HAudioShapeTokens.SectionCard,
                    modifier = Modifier.haudioConstrainedContentWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Сейчас в эфире${if (icyMetadata.stationName.isNotBlank()) " • ${icyMetadata.stationName}" else ""}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = icyMetadata.streamTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (stations.isEmpty()) {
            item(key = "empty_radio") {
                Column(
                    modifier = Modifier
                        .haudioConstrainedContentWidth()
                        .padding(vertical = 48.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Radio,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        text = "Список радиостанций пуст",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Нажмите +, чтобы добавить поток Icecast или Shoutcast с поддержкой ICY-тегов.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(stations, key = { it.id }) { station ->
                HAudioGlassSurface(
                    shape = HAudioShapeTokens.SectionCard,
                    modifier = Modifier
                        .haudioConstrainedContentWidth()
                        .clip(HAudioShapeTokens.SectionCard)
                        .clickable { onPlayStation(station) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Radio,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = station.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = buildString {
                                if (station.genre.isNotBlank()) append(station.genre)
                                if (station.bitrateKbps > 0) {
                                    if (isNotEmpty()) append(" • ")
                                    append("${station.bitrateKbps} kbps")
                                }
                                if (isEmpty()) append(station.streamUrl)
                            }
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onDeleteStation(station) }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Удалить радиостанцию",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddNetworkSourceDialog(
    onDismiss: () -> Unit,
    onSave: (NetworkSourceConfig, String) -> Unit,
) {
    var type by remember { mutableStateOf(NetworkSourceType.SMB) }
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf("445") }
    var path by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var useHttps by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = HAudioShapeTokens.DialogSheet,
        title = { Text("Добавить сетевой источник") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = type == NetworkSourceType.SMB,
                        onClick = {
                            type = NetworkSourceType.SMB
                            portText = "445"
                        },
                        label = { Text("SMB2/3") },
                    )
                    FilterChip(
                        selected = type == NetworkSourceType.WEBDAV,
                        onClick = {
                            type = NetworkSourceType.WEBDAV
                            portText = if (useHttps) "443" else "80"
                        },
                        label = { Text("WebDAV") },
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название (например, Home NAS)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Хост / IP (например, 192.168.1.10)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    label = { Text("Порт") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = {
                        Text(
                            if (type == NetworkSourceType.SMB) {
                                "Шара / папка (например, Music/Lossless)"
                            } else {
                                "Базовый путь (например, dav/music)"
                            },
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (type == NetworkSourceType.WEBDAV) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Использовать HTTPS",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = useHttps,
                            onCheckedChange = { checked ->
                                useHttps = checked
                                portText = if (checked) "443" else "80"
                            },
                        )
                    }
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Логин (пусто для гостя)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Пароль (шифруется в Keystore)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = host.isNotBlank() && (type == NetworkSourceType.WEBDAV || path.isNotBlank()),
                onClick = {
                    val defaultPort = when {
                        type == NetworkSourceType.SMB -> 445
                        useHttps -> 443
                        else -> 80
                    }
                    onSave(
                        NetworkSourceConfig(
                            name = name.ifBlank { host.trim() },
                            type = type,
                            host = host.trim(),
                            port = portText.toIntOrNull() ?: defaultPort,
                            shareOrBasePath = path.trim(),
                            username = username.trim(),
                            useHttps = useHttps,
                        ),
                        password,
                    )
                },
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Отмена")
            }
        },
    )
}

@Composable
private fun AddRadioStationDialog(
    onDismiss: () -> Unit,
    onSave: (RadioStation) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("") }
    var bitrateText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = HAudioShapeTokens.DialogSheet,
        title = { Text("Добавить радиостанцию") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название станции") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL потока (http:// или https://)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = genre,
                    onValueChange = { genre = it },
                    label = { Text("Жанр (опционально)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = bitrateText,
                    onValueChange = { bitrateText = it.filter(Char::isDigit).take(4) },
                    label = { Text("Битрейт kbps (опционально)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() &&
                    (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)),
                onClick = {
                    onSave(
                        RadioStation(
                            name = name.trim(),
                            streamUrl = url.trim(),
                            genre = genre.trim(),
                            bitrateKbps = bitrateText.toIntOrNull() ?: 0,
                        ),
                    )
                },
            ) {
                Text("Добавить")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Отмена")
            }
        },
    )
}
