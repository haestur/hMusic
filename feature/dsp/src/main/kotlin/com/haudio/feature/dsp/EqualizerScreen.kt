package com.haudio.feature.dsp

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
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
import com.haudio.core.model.DeviceEqProfile
import com.haudio.core.model.DspSettings
import com.haudio.core.model.EqFilterType
import com.haudio.core.model.EqPreset
import com.haudio.core.model.PeqBand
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
    val context = LocalContext.current

    val autoEqLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            val content = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!content.isNullOrBlank()) {
                viewModel.onIntent(EqualizerUiIntent.ImportAutoEqText(content))
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.onIntent(EqualizerUiIntent.RefreshOutputRoute)
    }

    EqualizerScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onImportAutoEqClick = { autoEqLauncher.launch(arrayOf("text/plain", "*/*")) },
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
    onImportAutoEqClick: () -> Unit = {},
) {
    HAudioGlassScaffold(
        modifier = modifier.fillMaxSize(),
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
                    if (state.selectedTab == EqualizerTab.GEQ) {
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
                    } else if (state.selectedTab == EqualizerTab.PEQ) {
                        Switch(
                            checked = state.settings.peqEnabled,
                            onCheckedChange = { onIntent(EqualizerUiIntent.SetPeqEnabled(it)) },
                            modifier = Modifier.padding(end = 12.dp),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .haudioConstrainedContentWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = innerPadding.calculateTopPadding() + 8.dp,
                        bottom = innerPadding.calculateBottomPadding() + 24.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TabRow(selectedTabIndex = state.selectedTab.ordinal) {
                    Tab(
                        selected = state.selectedTab == EqualizerTab.GEQ,
                        onClick = { onIntent(EqualizerUiIntent.SelectTab(EqualizerTab.GEQ)) },
                        text = { Text("GEQ 20") },
                    )
                    Tab(
                        selected = state.selectedTab == EqualizerTab.PEQ,
                        onClick = { onIntent(EqualizerUiIntent.SelectTab(EqualizerTab.PEQ)) },
                        text = { Text("PEQ (${state.settings.peqBands.size})") },
                    )
                    Tab(
                        selected = state.selectedTab == EqualizerTab.EFFECTS,
                        onClick = { onIntent(EqualizerUiIntent.SelectTab(EqualizerTab.EFFECTS)) },
                        text = { Text("Эффекты") },
                    )
                }

                when (state.selectedTab) {
                    EqualizerTab.GEQ -> {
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

                    EqualizerTab.PEQ -> {
                        ParametricEqSection(
                            peqEnabled = state.settings.peqEnabled,
                            bands = state.settings.peqBands,
                            importMessage = state.autoEqImportMessage,
                            onImportAutoEqClick = onImportAutoEqClick,
                            onDismissMessage = { onIntent(EqualizerUiIntent.ClearImportMessage) },
                            onAddBand = { onIntent(EqualizerUiIntent.AddPeqBand) },
                            onRemoveBand = { onIntent(EqualizerUiIntent.RemovePeqBand(it)) },
                            onUpdateBand = { idx, freq, gain, q, type, enabled ->
                                onIntent(
                                    EqualizerUiIntent.UpdatePeqBand(
                                        index = idx,
                                        frequencyHz = freq,
                                        gainDb = gain,
                                        qFactor = q,
                                        filterType = type,
                                        enabled = enabled,
                                    ),
                                )
                            },
                        )
                    }

                    EqualizerTab.EFFECTS -> {
                        EffectsAndBindingSection(
                            settings = state.settings,
                            activeRouteName = state.activeOutputRoute?.displayName ?: "Динамик",
                            onCrossfeedToggle = { onIntent(EqualizerUiIntent.SetCrossfeedEnabled(it)) },
                            onCrossfeedLevel = { onIntent(EqualizerUiIntent.SetCrossfeedLevel(it)) },
                            onSpeedChange = { onIntent(EqualizerUiIntent.SetPlaybackSpeed(it)) },
                            onPitchChange = { onIntent(EqualizerUiIntent.SetPitchSemitones(it)) },
                            onResetSpeedPitch = { onIntent(EqualizerUiIntent.ResetSpeedAndPitch) },
                            onBindDevice = { onIntent(EqualizerUiIntent.BindCurrentToActiveDevice) },
                            onDeleteDeviceProfile = { onIntent(EqualizerUiIntent.DeleteDeviceProfile(it)) },
                        )
                    }
                }
            }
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
private fun ParametricEqSection(
    peqEnabled: Boolean,
    bands: ImmutableList<PeqBand>,
    importMessage: String?,
    onImportAutoEqClick: () -> Unit,
    onDismissMessage: () -> Unit,
    onAddBand: () -> Unit,
    onRemoveBand: (Int) -> Unit,
    onUpdateBand: (Int, Float?, Float?, Float?, EqFilterType?, Boolean?) -> Unit,
) {
    HAudioGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = HAudioShapeTokens.SectionCard,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Параметрический эквалайзер (до ${DspSettings.MAX_PEQ_BANDS} полос)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (peqEnabled) "Активен в 64-bit Float конвейере" else "Выключен (включите тумблер справа сверху)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onImportAutoEqClick,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("AutoEQ (.txt)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = onAddBand,
                    enabled = bands.size < DspSettings.MAX_PEQ_BANDS,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Добавить полосу", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (!importMessage.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = importMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismissMessage) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                    }
                }
            }
        }
    }

    if (bands.isEmpty()) {
        HAudioGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = HAudioShapeTokens.SectionCard,
        ) {
            Text(
                text = "Нет полос PEQ. Нажмите «Добавить полосу» или импортируйте профиль AutoEQ (.txt).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    } else {
        bands.forEachIndexed { index, band ->
            PeqBandCard(
                index = index,
                band = band,
                onUpdate = { freq, gain, q, type, enabled ->
                    onUpdateBand(index, freq, gain, q, type, enabled)
                },
                onRemove = { onRemoveBand(index) },
            )
        }
    }
}

@Composable
private fun PeqBandCard(
    index: Int,
    band: PeqBand,
    onUpdate: (Float?, Float?, Float?, EqFilterType?, Boolean?) -> Unit,
    onRemove: () -> Unit,
) {
    HAudioGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = HAudioShapeTokens.SectionCard,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Полоса ${index + 1}: ${band.frequencyHz.roundToInt()} Hz • ${formatGainShort(band.gainDb)} dB • Q ${String.format(Locale.US, "%.2f", band.qFactor)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = band.enabled,
                    onCheckedChange = { onUpdate(null, null, null, null, it) },
                )
                IconButton(onClick = onRemove) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Удалить полосу")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                EqFilterType.entries.forEach { type ->
                    FilterChip(
                        selected = band.filterType == type,
                        onClick = { onUpdate(null, null, null, type, null) },
                        label = {
                            Text(
                                text = when (type) {
                                    EqFilterType.PEAKING -> "Peaking"
                                    EqFilterType.LOW_SHELF -> "Low Shelf"
                                    EqFilterType.HIGH_SHELF -> "High Shelf"
                                    EqFilterType.LOW_PASS -> "Low Pass"
                                    EqFilterType.HIGH_PASS -> "High Pass"
                                },
                            )
                        },
                    )
                }
            }

            // Logarithmic slider position 0..1 for 20 Hz..20000 Hz feels far more musical
            val logMin = kotlin.math.ln(DspSettings.MIN_PEQ_FREQ_HZ)
            val logMax = kotlin.math.ln(DspSettings.MAX_PEQ_FREQ_HZ)
            val freqFraction = ((kotlin.math.ln(band.frequencyHz.coerceAtLeast(20f)) - logMin) / (logMax - logMin))
                .coerceIn(0f, 1f)
            Slider(
                value = freqFraction,
                onValueChange = { frac ->
                    val hz = kotlin.math.exp(logMin + frac * (logMax - logMin))
                    onUpdate(hz, null, null, null, null)
                },
            )

            if (band.filterType != EqFilterType.LOW_PASS && band.filterType != EqFilterType.HIGH_PASS) {
                Slider(
                    value = band.gainDb,
                    onValueChange = { onUpdate(null, it, null, null, null) },
                    valueRange = DspSettings.MIN_GAIN_DB..DspSettings.MAX_GAIN_DB,
                )
            }

            Slider(
                value = band.qFactor,
                onValueChange = { onUpdate(null, null, it, null, null) },
                valueRange = DspSettings.MIN_Q_FACTOR..DspSettings.MAX_Q_FACTOR,
            )
        }
    }
}

@Composable
private fun EffectsAndBindingSection(
    settings: DspSettings,
    activeRouteName: String,
    onCrossfeedToggle: (Boolean) -> Unit,
    onCrossfeedLevel: (Float) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onResetSpeedPitch: () -> Unit,
    onBindDevice: () -> Unit,
    onDeleteDeviceProfile: (String) -> Unit,
) {
    HAudioGlassSurface(
        modifier = Modifier.fillMaxWidth(),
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Bauer Crossfeed",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Естественная звуковая сцена для наушников (~700 Гц)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.crossfeedEnabled,
                    onCheckedChange = onCrossfeedToggle,
                )
            }
            Slider(
                value = settings.crossfeedLevel,
                onValueChange = onCrossfeedLevel,
                enabled = settings.crossfeedEnabled,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Скорость: ${String.format(Locale.US, "%.2fx", settings.playbackSpeed)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                TextButton(onClick = onResetSpeedPitch) {
                    Text("Сброс 1.0x")
                }
            }
            Slider(
                value = settings.playbackSpeed,
                onValueChange = onSpeedChange,
                valueRange = DspSettings.MIN_SPEED..DspSettings.MAX_SPEED,
            )

            Text(
                text = "Тональность (Pitch): ${formatGainShort(settings.pitchSemitones)} ст.",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Slider(
                value = settings.pitchSemitones,
                onValueChange = onPitchChange,
                valueRange = DspSettings.MIN_PITCH_SEMITONES..DspSettings.MAX_PITCH_SEMITONES,
            )
        }
    }

    HAudioGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = HAudioShapeTokens.SectionCard,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Headphones,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Привязка пресетов к устройству",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Активный выход: $activeRouteName",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Button(
                onClick = onBindDevice,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Привязать текущие EQ/PEQ к этому выходу")
            }

            settings.deviceProfiles.forEach { profile: DeviceEqProfile ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile.deviceLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "GEQ: ${if (profile.eqEnabled) profile.activePresetName else "Выкл"} • PEQ: ${if (profile.peqEnabled) "${profile.peqBands.size} полос" else "Выкл"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onDeleteDeviceProfile(profile.deviceKey) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Удалить привязку")
                    }
                }
            }
        }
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
        shape = HAudioShapeTokens.SectionCard,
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
        shape = HAudioShapeTokens.SectionCard,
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

            drawLine(
                color = trackColor,
                start = Offset(centerX, paddingVertical),
                end = Offset(centerX, size.height - paddingVertical),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )

            drawLine(
                color = trackColor,
                start = Offset(centerX - 8.dp.toPx(), centerY),
                end = Offset(centerX + 8.dp.toPx(), centerY),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
            )

            drawLine(
                color = activeColor,
                start = Offset(centerX, centerY),
                end = Offset(centerX, thumbY),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )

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
        shape = HAudioShapeTokens.SectionCard,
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
        shape = HAudioShapeTokens.DialogSheet,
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
        shape = HAudioShapeTokens.DialogSheet,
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
