package com.haudio.feature.dsp

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.haudio.core.designsystem.components.HAudioGlassSurface
import com.haudio.core.designsystem.components.HAudioTopBar
import com.haudio.core.model.DspSettings
import com.haudio.core.model.EqPreset
import kotlinx.collections.immutable.ImmutableList
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
public fun EqualizerRoute(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EqualizerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    EqualizerScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onBackClick = onBackClick,
        modifier = modifier,
    )
}

@Composable
public fun EqualizerScreen(
    state: EqualizerUiState,
    onIntent: (EqualizerUiIntent) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            HAudioTopBar(
                title = "Эквалайзер и DSP",
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Назад",
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onIntent(EqualizerUiIntent.ResetToFlat) }) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Сбросить в Flat",
                        )
                    }
                    Switch(
                        checked = state.settings.eqEnabled,
                        onCheckedChange = { onIntent(EqualizerUiIntent.SetEqEnabled(it)) },
                        modifier = Modifier.padding(end = 12.dp),
                    )
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FrequencyResponseCard(
                bandGainsDb = state.settings.bandGainsDb,
                eqEnabled = state.settings.eqEnabled,
                activePresetName = state.settings.activePresetName,
            )

            PresetSelectorCard(
                presets = state.presets,
                activePresetName = state.settings.activePresetName,
                onSelectPreset = { onIntent(EqualizerUiIntent.SelectPreset(it)) },
                onSaveClick = { onIntent(EqualizerUiIntent.OpenSavePresetDialog) },
                onRequestDelete = { onIntent(EqualizerUiIntent.RequestDeletePreset(it)) },
            )

            GraphicBandsCard(
                bandGainsDb = state.settings.bandGainsDb,
                eqEnabled = state.settings.eqEnabled,
                onBandChange = { index, gain ->
                    onIntent(EqualizerUiIntent.SetBandGain(index, gain))
                },
            )

            AdditionalDspCard(
                preampDb = state.settings.preampDb,
                limiterEnabled = state.settings.limiterEnabled,
                balance = state.settings.balance,
                onPreampChange = { onIntent(EqualizerUiIntent.SetPreamp(it)) },
                onLimiterChange = { onIntent(EqualizerUiIntent.SetLimiterEnabled(it)) },
                onBalanceChange = { onIntent(EqualizerUiIntent.SetBalance(it)) },
            )
        }
    }

    if (state.showSavePresetDialog) {
        SavePresetDialog(
            onDismiss = { onIntent(EqualizerUiIntent.DismissSavePresetDialog) },
            onSave = { name -> onIntent(EqualizerUiIntent.SaveCustomPreset(name)) },
        )
    }

    val presetToDelete = state.presetToDelete
    if (presetToDelete != null) {
        DeletePresetDialog(
            presetName = presetToDelete.name,
            onDismiss = { onIntent(EqualizerUiIntent.DismissDeletePresetDialog) },
            onConfirm = { onIntent(EqualizerUiIntent.ConfirmDeletePreset(presetToDelete.name)) },
        )
    }
}

@Composable
private fun FrequencyResponseCard(
    bandGainsDb: ImmutableList<Float>,
    eqEnabled: Boolean,
    activePresetName: String,
) {
    val curveColor = if (eqEnabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    }
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    val zeroLineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)

    HAudioGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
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
                    text = "АЧХ (64-bit Float)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (eqEnabled) activePresetName else "Bypass ($activePresetName)",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (eqEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
            ) {
                val width = size.width
                val height = size.height
                val horizontalPadding = 8.dp.toPx()
                val verticalPadding = 10.dp.toPx()
                val chartWidth = (width - horizontalPadding * 2f).coerceAtLeast(1f)
                val chartHeight = (height - verticalPadding * 2f).coerceAtLeast(1f)
                val minDb = DspSettings.MIN_GAIN_DB
                val maxDb = DspSettings.MAX_GAIN_DB

                fun dbToY(db: Float): Float {
                    val normalized = (maxDb - db.coerceIn(minDb, maxDb)) / (maxDb - minDb)
                    return verticalPadding + normalized * chartHeight
                }

                listOf(15f, 7.5f, 0f, -7.5f, -15f).forEach { level ->
                    val y = dbToY(level)
                    drawLine(
                        color = if (level == 0f) zeroLineColor else gridColor,
                        start = Offset(horizontalPadding, y),
                        end = Offset(width - horizontalPadding, y),
                        strokeWidth = if (level == 0f) 1.5.dp.toPx() else 1.dp.toPx(),
                    )
                }

                val count = DspSettings.BAND_COUNT
                val points = (0 until count).map { idx ->
                    val x = horizontalPadding + (idx.toFloat() / (count - 1).coerceAtLeast(1)) * chartWidth
                    val gain = bandGainsDb.getOrNull(idx) ?: 0f
                    Offset(x, dbToY(gain))
                }

                if (points.size >= 2) {
                    val linePath = Path().apply {
                        moveTo(points.first().x, points.first().y)
                        for (i in 0 until points.lastIndex) {
                            val current = points[i]
                            val next = points[i + 1]
                            val controlX = (current.x + next.x) * 0.5f
                            cubicTo(controlX, current.y, controlX, next.y, next.x, next.y)
                        }
                    }

                    val baselineY = dbToY(0f)
                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(points.last().x, baselineY)
                        lineTo(points.first().x, baselineY)
                        close()
                    }

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                curveColor.copy(alpha = if (eqEnabled) 0.35f else 0.14f),
                                curveColor.copy(alpha = 0.03f),
                            ),
                        ),
                    )
                    drawPath(
                        path = linePath,
                        color = curveColor,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                    )

                    val dotRadius = 3.dp.toPx()
                    points.forEach { pt ->
                        drawCircle(
                            color = curveColor,
                            radius = dotRadius,
                            center = pt,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetSelectorCard(
    presets: ImmutableList<EqPreset>,
    activePresetName: String,
    onSelectPreset: (EqPreset) -> Unit,
    onSaveClick: () -> Unit,
    onRequestDelete: (EqPreset) -> Unit,
) {
    HAudioGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Пресеты",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                AssistChip(
                    onClick = onSaveClick,
                    label = { Text("Сохранить") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    items = presets,
                    key = { "${it.isBuiltIn}_${it.name}" },
                ) { preset ->
                    val selected = preset.name.equals(activePresetName, ignoreCase = true)
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectPreset(preset) },
                        label = {
                            Text(
                                text = preset.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingIcon = if (!preset.isBuiltIn) {
                            {
                                IconButton(
                                    onClick = { onRequestDelete(preset) },
                                    modifier = Modifier.size(18.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Удалить пресет ${preset.name}",
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun GraphicBandsCard(
    bandGainsDb: ImmutableList<Float>,
    eqEnabled: Boolean,
    onBandChange: (Int, Float) -> Unit,
) {
    HAudioGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "20 полос (31 Гц – 16 кГц)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "±15 дБ • шаг 0.5",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(
                    items = DspSettings.EQ_BAND_FREQUENCIES_HZ,
                    key = { _, freq -> freq },
                ) { index, freqHz ->
                    val gainDb = bandGainsDb.getOrNull(index) ?: 0f
                    EqBandColumn(
                        frequencyHz = freqHz,
                        gainDb = gainDb,
                        enabled = eqEnabled,
                        onGainChange = { newGain -> onBandChange(index, newGain) },
                    )
                }
            }
        }
    }
}

@Composable
private fun EqBandColumn(
    frequencyHz: Int,
    gainDb: Float,
    enabled: Boolean,
    onGainChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier.width(50.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = formatGainShort(gainDb),
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
        )

        VerticalEqSlider(
            gainDb = gainDb,
            enabled = enabled,
            onGainChange = onGainChange,
            modifier = Modifier
                .width(44.dp)
                .height(176.dp),
        )

        Text(
            text = formatFrequencyLabel(frequencyHz),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun VerticalEqSlider(
    gainDb: Float,
    enabled: Boolean,
    onGainChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeColor = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val thumbStrokeColor = MaterialTheme.colorScheme.surface

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val ratio = 1f - (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                    val raw = DspSettings.MIN_GAIN_DB + ratio * (DspSettings.MAX_GAIN_DB - DspSettings.MIN_GAIN_DB)
                    val snapped = (raw / DspSettings.GAIN_STEP_DB).roundToInt() * DspSettings.GAIN_STEP_DB
                    onGainChange(snapped.coerceIn(DspSettings.MIN_GAIN_DB, DspSettings.MAX_GAIN_DB))
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    val ratio = 1f - (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                    val raw = DspSettings.MIN_GAIN_DB + ratio * (DspSettings.MAX_GAIN_DB - DspSettings.MIN_GAIN_DB)
                    val snapped = (raw / DspSettings.GAIN_STEP_DB).roundToInt() * DspSettings.GAIN_STEP_DB
                    onGainChange(snapped.coerceIn(DspSettings.MIN_GAIN_DB, DspSettings.MAX_GAIN_DB))
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val paddingVertical = 10.dp.toPx()
            val usableHeight = (size.height - paddingVertical * 2f).coerceAtLeast(1f)
            val centerX = size.width * 0.5f
            val centerY = paddingVertical + usableHeight * 0.5f

            val normalized = ((DspSettings.MAX_GAIN_DB - gainDb.coerceIn(DspSettings.MIN_GAIN_DB, DspSettings.MAX_GAIN_DB)) /
                (DspSettings.MAX_GAIN_DB - DspSettings.MIN_GAIN_DB))
            val thumbY = paddingVertical + normalized * usableHeight

            // Full track
            drawLine(
                color = trackColor,
                start = Offset(centerX, paddingVertical),
                end = Offset(centerX, size.height - paddingVertical),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )

            // Center tick (0 dB)
            drawLine(
                color = trackColor,
                start = Offset(centerX - 8.dp.toPx(), centerY),
                end = Offset(centerX + 8.dp.toPx(), centerY),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
            )

            // Active fill from 0 dB center to thumb
            drawLine(
                color = activeColor,
                start = Offset(centerX, centerY),
                end = Offset(centerX, thumbY),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )

            // Thumb
            drawCircle(
                color = thumbStrokeColor,
                radius = 9.dp.toPx(),
                center = Offset(centerX, thumbY),
            )
            drawCircle(
                color = activeColor,
                radius = 7.dp.toPx(),
                center = Offset(centerX, thumbY),
            )
        }
    }
}

@Composable
private fun AdditionalDspCard(
    preampDb: Float,
    limiterEnabled: Boolean,
    balance: Float,
    onPreampChange: (Float) -> Unit,
    onLimiterChange: (Boolean) -> Unit,
    onBalanceChange: (Float) -> Unit,
) {
    HAudioGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Предусиление (Preamp)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${formatGainShort(preampDb)} дБ",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = preampDb,
                onValueChange = onPreampChange,
                valueRange = DspSettings.MIN_GAIN_DB..DspSettings.MAX_GAIN_DB,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Soft Limiter (защита от клиппинга)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Плавное ограничение пиков выше -0.1 dBFS",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = limiterEnabled,
                    onCheckedChange = onLimiterChange,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Баланс (L / R)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = formatBalanceLabel(balance),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = balance,
                onValueChange = onBalanceChange,
                valueRange = -1f..1f,
            )
        }
    }
}

@Composable
private fun SavePresetDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var presetName by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сохранить пресет") },
        text = {
            OutlinedTextField(
                value = presetName,
                onValueChange = { presetName = it },
                singleLine = true,
                label = { Text("Название пресета") },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(presetName) },
                enabled = presetName.trim().isNotEmpty(),
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        },
    )
}

@Composable
private fun DeletePresetDialog(
    presetName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Удалить пресет?") },
        text = { Text("Пользовательский пресет «$presetName» будет удален.") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Удалить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        },
    )
}

private fun formatFrequencyLabel(freqHz: Int): String =
    when {
        freqHz >= 1000 && freqHz % 1000 == 0 -> "${freqHz / 1000}k"
        freqHz >= 1000 -> String.format(Locale.US, "%.1fk", freqHz / 1000f)
        else -> "$freqHz"
    }

private fun formatGainShort(gainDb: Float): String {
    val normalized = if (abs(gainDb) < 0.05f) 0f else gainDb
    return if (normalized > 0f) {
        String.format(Locale.US, "+%.1f", normalized)
    } else {
        String.format(Locale.US, "%.1f", normalized)
    }
}

private fun formatBalanceLabel(balance: Float): String =
    when {
        abs(balance) < 0.03f -> "Центр"
        balance < 0f -> "L ${((-balance) * 100).roundToInt()}%"
        else -> "R ${(balance * 100).roundToInt()}%"
    }
