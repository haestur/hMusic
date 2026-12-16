package com.haudio.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.database.dao.NetworkSourceDao
import com.haudio.core.database.dao.RadioStationDao
import com.haudio.core.database.entity.NetworkSourceEntity
import com.haudio.core.database.entity.RadioStationEntity
import com.haudio.core.network.IcyMetadata
import com.haudio.core.network.NetworkSourceConfig
import com.haudio.core.network.NetworkSourceType
import com.haudio.core.network.RadioIcyStreamReader
import com.haudio.core.network.RadioStation
import com.haudio.core.network.RemoteFileEntry
import com.haudio.core.network.SecureCredentialsStore
import com.haudio.core.network.SmbBrowserClient
import com.haudio.core.network.WebDavBrowserClient
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SourcesViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val viewModelStore = ViewModelStore()

    private val networkSourcesFlow = MutableStateFlow<List<NetworkSourceEntity>>(emptyList())
    private val radioStationsFlow = MutableStateFlow<List<RadioStationEntity>>(emptyList())
    private val icyMetadataFlow = MutableStateFlow<IcyMetadata?>(null)

    private val networkSourceDao: NetworkSourceDao = mockk(relaxed = true)
    private val radioStationDao: RadioStationDao = mockk(relaxed = true)
    private val secureCredentialsStore: SecureCredentialsStore = mockk(relaxed = true)
    private val smbBrowserClient: SmbBrowserClient = mockk(relaxed = true)
    private val webDavBrowserClient: WebDavBrowserClient = mockk(relaxed = true)
    private val radioIcyStreamReader: RadioIcyStreamReader = mockk(relaxed = true)
    private val playbackController: PlaybackController = mockk(relaxed = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { networkSourceDao.observeAll() } returns networkSourcesFlow
        every { radioStationDao.observeAll() } returns radioStationsFlow
        every { radioIcyStreamReader.icyMetadata } returns icyMetadataFlow
        coEvery { networkSourceDao.upsert(any()) } returns 7L
        coEvery { radioStationDao.upsert(any()) } returns 3L
        justRun { secureCredentialsStore.savePassword(any(), any()) }
        justRun { secureCredentialsStore.deletePassword(any()) }
    }

    @AfterEach
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `saves SMB source with encrypted credentials browses directory and plays tracks`() = runTest(testDispatcher) {
        val config = NetworkSourceConfig(
            id = 7L,
            name = "Home NAS",
            type = NetworkSourceType.SMB,
            host = "192.168.1.50",
            port = 445,
            shareOrBasePath = "Music",
            username = "reader",
        )
        every { secureCredentialsStore.getPassword(7L) } returns "secret123"
        val audioEntry = RemoteFileEntry(
            name = "01 - Track.flac",
            remoteUri = "haudio-smb://7?path=01%20-%20Track.flac",
            relativePath = "01 - Track.flac",
            isDirectory = false,
            sizeBytes = 25_000_000L,
        )
        every { smbBrowserClient.listDirectory(config, "secret123", "") } returns listOf(audioEntry)

        val viewModel = createViewModel()

        viewModel.uiState.test {
            awaitItem()

            viewModel.onIntent(
                SourcesUiIntent.SaveNetworkSource(
                    config = config.copy(id = 0L),
                    password = "secret123",
                ),
            )
            coVerify(exactly = 1) { networkSourceDao.upsert(any()) }
            verify(exactly = 1) { secureCredentialsStore.savePassword(7L, "secret123") }

            networkSourcesFlow.value = listOf(
                NetworkSourceEntity(
                    id = 7L,
                    name = "Home NAS",
                    type = "SMB",
                    host = "192.168.1.50",
                    port = 445,
                    shareOrBasePath = "Music",
                    username = "reader",
                ),
            )
            val withSource = expectMostRecentItem()
            assertEquals(1, withSource.networkSources.size)

            viewModel.onIntent(SourcesUiIntent.OpenNetworkSource(config))
            val browsed = expectMostRecentItem()
            assertEquals(1, browsed.remoteEntries.size)

            viewModel.onIntent(SourcesUiIntent.PlayRemoteFile(audioEntry))
            verify(exactly = 1) {
                playbackController.playQueue(
                    match { it.size == 1 && it.first().uri == audioEntry.remoteUri },
                    0,
                    false,
                )
            }

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `plays internet radio station and reflects ICY metadata updates`() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        val station = RadioStation(
            id = 3L,
            name = "Hi-Res Ambient",
            streamUrl = "https://radio.example.com/stream",
            genre = "Ambient",
            bitrateKbps = 320,
        )

        viewModel.uiState.test {
            awaitItem()

            viewModel.onIntent(SourcesUiIntent.SelectTab(SourcesTab.RADIO))
            viewModel.onIntent(SourcesUiIntent.SaveRadioStation(station.copy(id = 0L)))
            coVerify(exactly = 1) { radioStationDao.upsert(any()) }

            viewModel.onIntent(SourcesUiIntent.PlayRadioStation(station))
            verify(exactly = 1) {
                playbackController.playQueue(
                    match { it.size == 1 && it.first().format == "RADIO" && it.first().uri == station.streamUrl },
                    0,
                    false,
                )
            }

            icyMetadataFlow.value = IcyMetadata(
                streamTitle = "Carbon Based Lifeforms - Photosynthesis",
                artist = "Carbon Based Lifeforms",
                title = "Photosynthesis",
                stationName = "Hi-Res Ambient",
                bitrateKbps = 320,
            )
            val updated = expectMostRecentItem()
            assertEquals("Photosynthesis", updated.icyMetadata?.title)

            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createViewModel(): SourcesViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = SourcesViewModel(
                networkSourceDao = networkSourceDao,
                radioStationDao = radioStationDao,
                secureCredentialsStore = secureCredentialsStore,
                smbBrowserClient = smbBrowserClient,
                webDavBrowserClient = webDavBrowserClient,
                radioIcyStreamReader = radioIcyStreamReader,
                playbackController = playbackController,
                ioDispatcher = testDispatcher,
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)[SourcesViewModel::class.java]
    }
}
