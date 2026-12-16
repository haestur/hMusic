package com.haudio.feature.analyzer

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.haudio.core.audioengine.AudioEngineController
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.audioengine.ProbedStreamMetadata
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.mapper.toDomain
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.SignalPath
import com.haudio.feature.analyzer.di.AnalyzerDefaultDispatcher
import com.haudio.feature.analyzer.di.AnalyzerIoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@Immutable
public data class AnalyzerUiState(
    public val track: AudioTrack? = null,
    public val probedMetadata: ProbedStreamMetadata? = null,
    public val signalPath: SignalPath? = null,
    public val flacMd5Hex: String? = null,
    public val dynamicRangeDb: Double? = null,
    public val truePeakDbtp: Double? = null,
    public val spectrogram: SpectrogramData? = null,
    public val isLoading: Boolean = true,
    public val isAnalyzingSpectrum: Boolean = false,
    public val errorMessage: String? = null,
)

public sealed interface AnalyzerUiIntent {
    public data object GenerateSpectrogram : AnalyzerUiIntent
    public data object RefreshSignalPath : AnalyzerUiIntent
}

@HiltViewModel
public class AnalyzerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val trackDao: TrackDao,
    private val audioEngineController: AudioEngineController,
    private val playbackController: PlaybackController,
    @ApplicationContext private val context: Context,
    @AnalyzerIoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    @AnalyzerDefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val trackId: String? = savedStateHandle.get<String>(ARG_TRACK_ID)
    private val _uiState = MutableStateFlow(AnalyzerUiState())
    public val uiState: StateFlow<AnalyzerUiState> = _uiState.asStateFlow()

    init {
        loadTrackMetadata()
    }

    public fun onIntent(intent: AnalyzerUiIntent) {
        when (intent) {
            AnalyzerUiIntent.GenerateSpectrogram -> runOnDemandAnalysis()
            AnalyzerUiIntent.RefreshSignalPath -> _uiState.update {
                it.copy(signalPath = runCatching { audioEngineController.currentSignalPath() }.getOrNull())
            }
        }
    }

    private fun loadTrackMetadata() {
        viewModelScope.launch {
            val resolvedTrack = withContext(ioDispatcher) {
                val fromDb = trackId?.takeIf { it.isNotBlank() }?.let { id ->
                    trackDao.getTrackById(id)?.toDomain()
                }
                fromDb ?: playbackController.state.value.currentTrack
            }

            val signalPath = runCatching { audioEngineController.currentSignalPath() }.getOrNull()
            if (resolvedTrack == null) {
                _uiState.update {
                    it.copy(
                        track = null,
                        signalPath = signalPath,
                        isLoading = false,
                        errorMessage = "Трек не выбран",
                    )
                }
                return@launch
            }

            val (probed, flacMd5) = withContext(ioDispatcher) {
                val uri = runCatching { Uri.parse(resolvedTrack.uri) }.getOrNull()
                val probe = if (uri != null) {
                    runCatching {
                        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                            audioEngineController.probeFd(pfd.fd)
                        }
                    }.getOrNull()
                } else {
                    null
                }

                val md5 = if (uri != null && resolvedTrack.format.equals("FLAC", ignoreCase = true)) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            FftAnalyzer.extractFlacMd5Hex(stream)
                        }
                    }.getOrNull()
                } else {
                    null
                }
                probe to md5
            }

            _uiState.update {
                it.copy(
                    track = resolvedTrack,
                    probedMetadata = probed,
                    signalPath = signalPath,
                    flacMd5Hex = flacMd5,
                    isLoading = false,
                )
            }
        }
    }

    private fun runOnDemandAnalysis() {
        val track = _uiState.value.track ?: return
        if (_uiState.value.isAnalyzingSpectrum) return

        viewModelScope.launch {
            _uiState.update { it.copy(isAnalyzingSpectrum = true, errorMessage = null) }

            val chunk = withContext(ioDispatcher) {
                val uri = runCatching { Uri.parse(track.uri) }.getOrNull() ?: return@withContext null
                val startOffset = (track.cueStartMs + (track.durationMs / 4L).coerceAtLeast(0L))
                runCatching {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        audioEngineController.decodeAnalysisPcm(
                            fd = pfd.fd,
                            offsetMs = startOffset,
                            maxFrames = 131_072,
                        )
                    }
                }.getOrNull()
            }

            if (chunk == null || chunk.monoSamples.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isAnalyzingSpectrum = false,
                        errorMessage = "Не удалось декодировать аудиопоток для анализа",
                    )
                }
                return@launch
            }

            val (spectrum, dynamics) = withContext(defaultDispatcher) {
                val spec = FftAnalyzer.computeSpectrogram(
                    samples = chunk.monoSamples,
                    sampleRateHz = chunk.sampleRateHz,
                )
                val dyn = FftAnalyzer.calculateDynamics(
                    samples = chunk.monoSamples,
                    sampleRateHz = chunk.sampleRateHz,
                )
                spec to dyn
            }

            _uiState.update {
                it.copy(
                    spectrogram = spectrum,
                    dynamicRangeDb = dynamics.dynamicRangeDb,
                    truePeakDbtp = dynamics.truePeakDbtp,
                    isAnalyzingSpectrum = false,
                )
            }
        }
    }

    public companion object {
        public const val ARG_TRACK_ID: String = "trackId"
    }
}
