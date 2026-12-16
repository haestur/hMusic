package com.haudio.feature.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.database.dao.NetworkSourceDao
import com.haudio.core.database.dao.RadioStationDao
import com.haudio.core.database.entity.NetworkSourceEntity
import com.haudio.core.database.entity.RadioStationEntity
import com.haudio.core.model.AudioTrack
import com.haudio.core.network.IcyMetadata
import com.haudio.core.network.NetworkAudioExtensions
import com.haudio.core.network.NetworkSourceConfig
import com.haudio.core.network.NetworkSourceType
import com.haudio.core.network.RadioIcyStreamReader
import com.haudio.core.network.RadioStation
import com.haudio.core.network.RemoteFileEntry
import com.haudio.core.network.SecureCredentialsStore
import com.haudio.core.network.SmbBrowserClient
import com.haudio.core.network.WebDavBrowserClient
import com.haudio.feature.library.di.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

public enum class SourcesTab {
    NETWORK_DRIVES,
    RADIO,
}

@Immutable
public data class SourcesUiState(
    public val activeTab: SourcesTab = SourcesTab.NETWORK_DRIVES,
    public val networkSources: ImmutableList<NetworkSourceConfig> = persistentListOf(),
    public val radioStations: ImmutableList<RadioStation> = persistentListOf(),
    public val activeSource: NetworkSourceConfig? = null,
    public val currentRelativePath: String = "",
    public val remoteEntries: ImmutableList<RemoteFileEntry> = persistentListOf(),
    public val isBrowsing: Boolean = false,
    public val icyMetadata: IcyMetadata? = null,
    public val statusMessage: String? = null,
)

public sealed interface SourcesUiIntent {
    public data class SelectTab(public val tab: SourcesTab) : SourcesUiIntent
    public data class SaveNetworkSource(
        public val config: NetworkSourceConfig,
        public val password: String,
    ) : SourcesUiIntent

    public data class DeleteNetworkSource(public val sourceId: Long) : SourcesUiIntent
    public data class OpenNetworkSource(public val config: NetworkSourceConfig) : SourcesUiIntent
    public data class OpenDirectory(public val relativePath: String) : SourcesUiIntent
    public data object NavigateUpDirectory : SourcesUiIntent
    public data object CloseBrowser : SourcesUiIntent
    public data class PlayRemoteFile(public val entry: RemoteFileEntry) : SourcesUiIntent
    public data class SaveRadioStation(public val station: RadioStation) : SourcesUiIntent
    public data class DeleteRadioStation(public val stationId: Long) : SourcesUiIntent
    public data class PlayRadioStation(public val station: RadioStation) : SourcesUiIntent
    public data object ClearStatusMessage : SourcesUiIntent
}

private data class SourcesLocalState(
    val activeTab: SourcesTab = SourcesTab.NETWORK_DRIVES,
    val activeSource: NetworkSourceConfig? = null,
    val currentRelativePath: String = "",
    val remoteEntries: ImmutableList<RemoteFileEntry> = persistentListOf(),
    val isBrowsing: Boolean = false,
    val statusMessage: String? = null,
)

@HiltViewModel
public class SourcesViewModel @Inject constructor(
    private val networkSourceDao: NetworkSourceDao,
    private val radioStationDao: RadioStationDao,
    private val secureCredentialsStore: SecureCredentialsStore,
    private val smbBrowserClient: SmbBrowserClient,
    private val webDavBrowserClient: WebDavBrowserClient,
    radioIcyStreamReader: RadioIcyStreamReader,
    private val playbackController: PlaybackController,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val localState = MutableStateFlow(SourcesLocalState())

    public val uiState: StateFlow<SourcesUiState> = combine(
        localState,
        networkSourceDao.observeAll(),
        radioStationDao.observeAll(),
        radioIcyStreamReader.icyMetadata,
    ) { local, sources, stations, icy ->
        SourcesUiState(
            activeTab = local.activeTab,
            networkSources = sources.map { it.toConfig() }.toImmutableList(),
            radioStations = stations.map { it.toDomain() }.toImmutableList(),
            activeSource = local.activeSource,
            currentRelativePath = local.currentRelativePath,
            remoteEntries = local.remoteEntries,
            isBrowsing = local.isBrowsing,
            icyMetadata = icy,
            statusMessage = local.statusMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SourcesUiState(),
    )

    public fun onIntent(intent: SourcesUiIntent) {
        when (intent) {
            is SourcesUiIntent.SelectTab -> {
                localState.update { it.copy(activeTab = intent.tab, statusMessage = null) }
            }

            is SourcesUiIntent.SaveNetworkSource -> saveNetworkSource(intent.config, intent.password)
            is SourcesUiIntent.DeleteNetworkSource -> deleteNetworkSource(intent.sourceId)
            is SourcesUiIntent.OpenNetworkSource -> loadDirectory(intent.config, "")
            is SourcesUiIntent.OpenDirectory -> {
                val active = localState.value.activeSource ?: return
                loadDirectory(active, intent.relativePath)
            }

            SourcesUiIntent.NavigateUpDirectory -> {
                val state = localState.value
                val active = state.activeSource ?: return
                if (state.currentRelativePath.isBlank()) {
                    localState.update {
                        it.copy(activeSource = null, remoteEntries = persistentListOf())
                    }
                } else {
                    val parent = state.currentRelativePath.substringBeforeLast('/', missingDelimiterValue = "")
                    loadDirectory(active, parent)
                }
            }

            SourcesUiIntent.CloseBrowser -> {
                localState.update {
                    it.copy(
                        activeSource = null,
                        currentRelativePath = "",
                        remoteEntries = persistentListOf(),
                        isBrowsing = false,
                    )
                }
            }

            is SourcesUiIntent.PlayRemoteFile -> playRemoteEntry(intent.entry)
            is SourcesUiIntent.SaveRadioStation -> saveRadioStation(intent.station)
            is SourcesUiIntent.DeleteRadioStation -> deleteRadioStation(intent.stationId)
            is SourcesUiIntent.PlayRadioStation -> playRadioStation(intent.station)
            SourcesUiIntent.ClearStatusMessage -> localState.update { it.copy(statusMessage = null) }
        }
    }

    private fun saveNetworkSource(config: NetworkSourceConfig, password: String) {
        viewModelScope.launch {
            val savedId = withContext(ioDispatcher) {
                val entity = NetworkSourceEntity(
                    id = config.id,
                    name = config.name.trim(),
                    type = config.type.name,
                    host = config.host.trim(),
                    port = config.port,
                    shareOrBasePath = config.shareOrBasePath.trim(),
                    username = config.username.trim(),
                    useHttps = config.useHttps,
                    addedAtEpochSec = System.currentTimeMillis() / 1_000L,
                )
                val rowId = networkSourceDao.upsert(entity)
                if (password.isNotBlank() || config.id == 0L) {
                    secureCredentialsStore.savePassword(rowId, password)
                }
                rowId
            }
            localState.update {
                it.copy(statusMessage = "Источник «${config.name}» сохранен (#$savedId)")
            }
        }
    }

    private fun deleteNetworkSource(sourceId: Long) {
        viewModelScope.launch {
            withContext(ioDispatcher) {
                networkSourceDao.deleteById(sourceId)
                secureCredentialsStore.deletePassword(sourceId)
            }
            if (localState.value.activeSource?.id == sourceId) {
                localState.update {
                    it.copy(
                        activeSource = null,
                        currentRelativePath = "",
                        remoteEntries = persistentListOf(),
                    )
                }
            }
        }
    }

    private fun loadDirectory(config: NetworkSourceConfig, relativePath: String) {
        viewModelScope.launch {
            localState.update {
                it.copy(
                    activeSource = config,
                    currentRelativePath = relativePath,
                    isBrowsing = true,
                    statusMessage = null,
                )
            }
            val result = withContext(ioDispatcher) {
                runCatching {
                    val password = secureCredentialsStore.getPassword(config.id)
                    when (config.type) {
                        NetworkSourceType.SMB -> smbBrowserClient.listDirectory(config, password, relativePath)
                        NetworkSourceType.WEBDAV -> webDavBrowserClient.listDirectory(config, password, relativePath)
                        NetworkSourceType.INTERNET_RADIO -> emptyList()
                    }
                }
            }
            result.onSuccess { entries ->
                localState.update {
                    it.copy(
                        remoteEntries = entries.toImmutableList(),
                        isBrowsing = false,
                    )
                }
            }.onFailure { error ->
                localState.update {
                    it.copy(
                        isBrowsing = false,
                        statusMessage = "Ошибка подключения: ${error.localizedMessage ?: "проверьте хост и доступ"}",
                    )
                }
            }
        }
    }

    private fun playRemoteEntry(entry: RemoteFileEntry) {
        val state = localState.value
        val activeSource = state.activeSource ?: return
        val audioEntries = state.remoteEntries.filter { !it.isDirectory }
        val startIndex = audioEntries.indexOfFirst { it.remoteUri == entry.remoteUri }.coerceAtLeast(0)
        val queue = audioEntries.map { item ->
            AudioTrack(
                id = "net_${activeSource.id}_${item.remoteUri.hashCode()}",
                uri = item.remoteUri,
                filePath = item.relativePath,
                title = item.name.substringBeforeLast('.').ifBlank { item.name },
                artist = activeSource.name,
                album = state.currentRelativePath.ifBlank { activeSource.shareOrBasePath },
                albumArtist = activeSource.name,
                durationMs = 0L,
                trackNumber = 0,
                discNumber = 0,
                year = 0,
                genre = activeSource.type.name,
                bitrateKbps = 0,
                sampleRateHz = 44_100,
                bitDepth = 16,
                format = NetworkAudioExtensions.extensionOrDefault(item.name).uppercase(),
                sizeBytes = item.sizeBytes,
                dateAddedEpochSec = 0L,
                albumArtUri = null,
                sourceId = activeSource.type.name.lowercase(),
            )
        }
        if (queue.isNotEmpty()) {
            playbackController.playQueue(queue, startIndex)
        }
    }

    private fun saveRadioStation(station: RadioStation) {
        viewModelScope.launch {
            withContext(ioDispatcher) {
                radioStationDao.upsert(
                    RadioStationEntity(
                        id = station.id,
                        name = station.name.trim(),
                        streamUrl = station.streamUrl.trim(),
                        genre = station.genre.trim(),
                        bitrateKbps = station.bitrateKbps,
                        artworkUrl = station.artworkUrl.trim(),
                        addedAtEpochSec = System.currentTimeMillis() / 1_000L,
                    ),
                )
            }
            localState.update {
                it.copy(statusMessage = "Станция «${station.name}» добавлена")
            }
        }
    }

    private fun deleteRadioStation(stationId: Long) {
        viewModelScope.launch {
            withContext(ioDispatcher) {
                radioStationDao.deleteById(stationId)
            }
        }
    }

    private fun playRadioStation(station: RadioStation) {
        val track = AudioTrack(
            id = "radio_${station.id}",
            uri = station.streamUrl,
            filePath = station.streamUrl,
            title = station.name,
            artist = station.genre.ifBlank { "Интернет-радио" },
            album = "Live ICY Stream",
            albumArtist = station.name,
            durationMs = 0L,
            trackNumber = 0,
            discNumber = 0,
            year = 0,
            genre = station.genre.ifBlank { "Radio" },
            bitrateKbps = station.bitrateKbps,
            sampleRateHz = 44_100,
            bitDepth = 16,
            format = "RADIO",
            sizeBytes = 0L,
            dateAddedEpochSec = 0L,
            albumArtUri = station.artworkUrl.ifBlank { null },
            sourceId = "radio",
        )
        playbackController.playQueue(listOf(track), startIndex = 0)
    }

    private fun NetworkSourceEntity.toConfig(): NetworkSourceConfig = NetworkSourceConfig(
        id = id,
        name = name,
        type = if (type.equals("WEBDAV", ignoreCase = true)) {
            NetworkSourceType.WEBDAV
        } else {
            NetworkSourceType.SMB
        },
        host = host,
        port = port,
        shareOrBasePath = shareOrBasePath,
        username = username,
        useHttps = useHttps,
    )

    private fun RadioStationEntity.toDomain(): RadioStation = RadioStation(
        id = id,
        name = name,
        streamUrl = streamUrl,
        genre = genre,
        bitrateKbps = bitrateKbps,
        artworkUrl = artworkUrl,
    )
}
