package com.haudio.feature.analyzer

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.haudio.core.designsystem.components.HAudioGlassScaffold
import com.haudio.core.designsystem.components.HAudioGlassSurface
import com.haudio.core.designsystem.components.HAudioTopBar
import com.haudio.core.designsystem.components.haudioConstrainedContentWidth
import com.haudio.core.designsystem.theme.HAudioShapeTokens
import com.haudio.core.model.AudioFormatFormatter
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.SignalPath
import java.util.Locale
import kotlin.math.roundToInt

@Composable
public fun AnalyzerRoute(
    onBackClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: AnalyzerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AnalyzerScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onBackClick = onBackClick,
        modifier = modifier,
    )
}

@Composable
public fun AnalyzerScreen(
    state: AnalyzerUiState,
    onIntent: (AnalyzerUiIntent) -> Unit = {},
    onBackClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    HAudioGlassScaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            HAudioTopBar(
                title = "Анализатор и Signal Path",
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Назад",
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onIntent(AnalyzerUiIntent.RefreshSignalPath) }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Обновить Signal Path",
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
                    bottom = innerPadding.calculateBottomPadding() + 24.dp,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                state.signalPath?.let { path ->
                    item(key = "signal_path") {
                        SignalPathCard(signalPath = path)
                    }
                }

                state.track?.let { track ->
                    item(key = "audio_info") {
                        AudioInfoCard(
                            track = track,
                            probed = state.probedMetadata,
                            flacMd5 = state.flacMd5Hex,
                        )
                    }
                }

                item(key = "spectrogram_and_dr") {
                    SpectrogramAndDynamicsCard(
                        state = state,
                        onGenerateClick = { onIntent(AnalyzerUiIntent.GenerateSpectrogram) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SignalPathCard(signalPath: SignalPath) {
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Путь сигнала (Signal Path)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (signalPath.isBitPerfect) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = HAudioShapeTokens.FormatBadge,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.height(14.dp),
                            )
                            Text(
                                text = "Bit-Perfect",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }

            SignalStageRow(step = "Источник", value = signalPath.sourceDescription)
            signalPath.dspStages.forEachIndexed { idx, stage ->
                SignalStageRow(step = "DSP ${idx + 1}", value = stage)
            }
            SignalStageRow(step = "Вывод", value = signalPath.outputDescription)
        }
    }
}

@Composable
private fun SignalStageRow(
    step: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = step,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AudioInfoCard(
    track: AudioTrack,
    probed: com.haudio.core.audioengine.ProbedStreamMetadata?,
    flacMd5: String?,
) {
    val sampleRate = probed?.sampleRateHz?.takeIf { it > 0 } ?: track.sampleRateHz
    val bitDepth = probed?.bitDepth?.takeIf { it > 0 } ?: track.bitDepth
    val bitrateKbps = probed?.bitrateKbps?.takeIf { it > 0 } ?: track.bitrateKbps
    val channels = probed?.channels?.takeIf { it > 0 } ?: 2

    HAudioGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .haudioConstrainedContentWidth(),
        shape = HAudioShapeTokens.SectionCard,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Свойства аудиопотока",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            AudioInfoRow(label = "Трек", value = "${track.artist} — ${track.title}")
            AudioInfoRow(label = "Формат / кодек", value = "${track.format} (${probed?.codecName ?: "media"})")
            AudioInfoRow(
                label = "Частота и разрядность",
                value = AudioFormatFormatter.formatSampleRateAndBitDepth(
                    sampleRateHz = sampleRate,
                    bitDepth = bitDepth,
                ).ifBlank { "Не определено" },
            )
            AudioInfoRow(
                label = "Битрейт / каналы",
                value = "${if (bitrateKbps > 0) "$bitrateKbps kbps" else "VBR/Lossless"} • $channels ch",
            )
            AudioInfoRow(
                label = "Размер файла",
                value = formatFileSize(track.sizeBytes),
            )
            if (track.replayGainTrackDb != null || track.replayGainAlbumDb != null) {
                val rgTrack = track.replayGainTrackDb?.let { String.format(Locale.US, "%+.2f dB", it) } ?: "—"
                val rgAlbum = track.replayGainAlbumDb?.let { String.format(Locale.US, "%+.2f dB", it) } ?: "—"
                AudioInfoRow(label = "ReplayGain", value = "Track $rgTrack / Album $rgAlbum")
            }
            if (!flacMd5.isNullOrBlank()) {
                AudioInfoRow(label = "FLAC MD5", value = flacMd5)
            }
            AudioInfoRow(label = "Путь", value = track.filePath)
        }
    }
}

@Composable
private fun AudioInfoRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SpectrogramAndDynamicsCard(
    state: AnalyzerUiState,
    onGenerateClick: () -> Unit,
) {
    HAudioGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .haudioConstrainedContentWidth(),
        shape = HAudioShapeTokens.SectionCard,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "FFT-спектрограмма и динамический диапазон",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = HAudioShapeTokens.ListRow,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Dynamic Range",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = state.dynamicRangeDb?.let { "DR${it.roundToInt()}" } ?: "—",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = HAudioShapeTokens.ListRow,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "True Peak",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = state.truePeakDbtp?.let { String.format(Locale.US, "%.2f dBTP", it) } ?: "—",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            if (state.isAnalyzingSpectrum) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            } else if (state.spectrogram != null && state.spectrogram.columns.isNotEmpty()) {
                val spec = state.spectrogram
                Text(
                    text = "0 – ${AudioFormatFormatter.formatSampleRate(spec.sampleRateHz / 2)} • срез ~${AudioFormatFormatter.formatSampleRate(spec.estimatedCutoffHz)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SpectrogramCanvas(
                    columns = spec.columns,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                )
            }

            if (!state.errorMessage.isNullOrBlank()) {
                Text(
                    text = state.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Button(
                onClick = onGenerateClick,
                enabled = state.track != null && !state.isAnalyzingSpectrum,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (state.spectrogram == null) "Построить спектрограмму (FFT)" else "Пересчитать спектр")
            }
        }
    }
}

@Composable
private fun SpectrogramCanvas(
    columns: List<FloatArray>,
    modifier: Modifier = Modifier,
) {
    // Scientific spectrogram heat map palette
    val c0 = Color(0xFF070812)
    val c1 = Color(0xFF28115D)
    val c2 = Color(0xFF8C216B)
    val c3 = Color(0xFFE55D28)
    val c4 = Color(0xFFFCDE5A)

    fun mapDbToColor(db: Float): Color {
        val norm = ((db + 100f) / 100f).coerceIn(0f, 1f)
        return when {
            norm < 0.25f -> lerp(c0, c1, norm / 0.25f)
            norm < 0.50f -> lerp(c1, c2, (norm - 0.25f) / 0.25f)
            norm < 0.78f -> lerp(c2, c3, (norm - 0.50f) / 0.28f)
            else -> lerp(c3, c4, (norm - 0.78f) / 0.22f)
        }
    }

    Canvas(modifier = modifier) {
        val numCols = columns.size.coerceAtLeast(1)
        val numBins = columns.firstOrNull()?.size?.coerceAtLeast(1) ?: return@Canvas
        val colWidth = size.width / numCols.toFloat()
        val binStride = (numBins / 64).coerceAtLeast(1)
        val rows = numBins / binStride
        val cellHeight = size.height / rows.toFloat()

        for (xIdx in columns.indices) {
            val col = columns[xIdx]
            val x = xIdx * colWidth
            for (r in 0 until rows) {
                val binIdx = r * binStride
                val db = col.getOrElse(binIdx) { -100f }
                val y = size.height - ((r + 1) * cellHeight)
                drawRect(
                    color = mapDbToColor(db),
                    topLeft = Offset(x, y),
                    size = Size(colWidth + 0.5f, cellHeight + 0.5f),
                )
            }
        }
    }
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "—"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.2f МБ", mb)
    } else {
        "${bytes / 1024L} КБ"
    }
}
