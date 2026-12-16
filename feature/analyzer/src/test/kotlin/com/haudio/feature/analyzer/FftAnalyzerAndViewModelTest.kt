package com.haudio.feature.analyzer

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.haudio.core.audioengine.AudioEngineController
import com.haudio.core.audioengine.DecodedAnalysisChunk
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.audioengine.ProbedStreamMetadata
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.entity.TrackEntity
import com.haudio.core.model.SignalPath
import io.mockk.coEvery
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalCoroutinesApi::class)
class FftAnalyzerAndViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val viewModelStore = ViewModelStore()

    private val trackDao: TrackDao = mockk(relaxed = true)
    private val audioEngineController: AudioEngineController = mockk(relaxed = true)
    private val playbackController: PlaybackController = mockk(relaxed = true)
    private val context: Context = mockk(relaxed = true)
    private val contentResolver: ContentResolver = mockk(relaxed = true)
    private val pfd: ParcelFileDescriptor = mockk(relaxed = true)
    private val mockedUri: Uri = mockk(relaxed = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockedUri
        every { context.contentResolver } returns contentResolver
        every { contentResolver.openFileDescriptor(any(), any()) } returns pfd
        every { pfd.fd } returns 77
        justRun { pfd.close() }
    }

    @AfterEach
    fun tearDown() {
        viewModelStore.clear()
        unmockkStatic(Uri::class)
        Dispatchers.resetMain()
    }

    @Test
    fun `detects peak frequency in FFT spectrum and computes dynamics metrics`() {
        val sampleRate = 48_000
        val samples = FloatArray(16_384) { idx ->
            (0.5 * sin(2.0 * PI * 3_000.0 * idx / sampleRate)).toFloat()
        }
        val spectrum = FftAnalyzer.computePowerSpectrumDb(samples, offset = 0, fftSize = 1024)
        assertEquals(512, spectrum.size)
        val peakBin = spectrum.indices.maxByOrNull { spectrum[it] } ?: 0
        val peakHz = peakBin.toFloat() * sampleRate / 1024f
        assertTrue(peakHz in 2_900f..3_100f)

        val spectrogram = FftAnalyzer.computeSpectrogram(samples, sampleRateHz = sampleRate)
        assertTrue(spectrogram.columns.isNotEmpty())

        val dynamics = FftAnalyzer.calculateDynamics(samples, sampleRateHz = sampleRate)
        assertTrue(dynamics.truePeakDbtp <= -5.0 && dynamics.truePeakDbtp >= -7.0)
        assertTrue(dynamics.dynamicRangeDb > 0.0)
    }

    @Test
    fun `loads track metadata signal path and generates spectrogram on demand`() = runTest(testDispatcher) {
        val entity = TrackEntity(
            id = "track-1",
            uri = "content://media/external/audio/media/1",
            filePath = "/Music/song.flac",
            title = "Song",
            artist = "Artist",
            album = "Album",
            albumArtist = "Artist",
            durationMs = 120_000L,
            trackNumber = 1,
            discNumber = 1,
            year = 2024,
            genre = "Ambient",
            bitrateKbps = 2100,
            sampleRateHz = 96_000,
            bitDepth = 24,
            format = "FLAC",
            sizeBytes = 35_000_000L,
            dateAddedEpochSec = 1_700_000_000L,
            albumArtUri = null,
            sourceId = "local",
        )
        coEvery { trackDao.getTrackById("track-1") } returns entity
        every { audioEngineController.currentSignalPath() } returns SignalPath(
            sourceDescription = "FLAC 24-bit / 96 kHz",
            dspStages = listOf("64-bit IEEE 754 Float"),
            outputDescription = "Direct USB DAC",
            isBitPerfect = true,
        )
        every { audioEngineController.probeFd(77) } returns ProbedStreamMetadata(
            codecName = "flac",
            sampleRateHz = 96_000,
            bitDepth = 24,
            channels = 2,
            bitrateKbps = 2100,
            durationMs = 120_000L,
        )

        val pcmSamples = FloatArray(8_192) { idx ->
            (0.4 * sin(2.0 * PI * 1_000.0 * idx / 96_000.0)).toFloat()
        }
        every { audioEngineController.decodeAnalysisPcm(77, any(), any()) } returns DecodedAnalysisChunk(
            sampleRateHz = 96_000,
            channels = 2,
            monoSamples = pcmSamples,
        )

        val viewModel = createViewModel("track-1")

        viewModel.uiState.test {
            val loaded = expectMostRecentItem()
            assertEquals("Song", loaded.track?.title)
            assertEquals("flac", loaded.probedMetadata?.codecName)
            assertTrue(loaded.signalPath?.isBitPerfect == true)

            viewModel.onIntent(AnalyzerUiIntent.GenerateSpectrogram)
            val analyzed = expectMostRecentItem()
            assertNotNull(analyzed.spectrogram)
            assertNotNull(analyzed.dynamicRangeDb)
            assertNotNull(analyzed.truePeakDbtp)

            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createViewModel(trackId: String): AnalyzerViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AnalyzerViewModel(
                savedStateHandle = SavedStateHandle(mapOf(AnalyzerViewModel.ARG_TRACK_ID to trackId)),
                trackDao = trackDao,
                audioEngineController = audioEngineController,
                playbackController = playbackController,
                context = context,
                ioDispatcher = testDispatcher,
                defaultDispatcher = testDispatcher,
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)[AnalyzerViewModel::class.java]
    }
}
