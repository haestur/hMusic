package com.haudio.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.haudio.core.designsystem.components.HAudioGlassScaffold
import com.haudio.core.designsystem.components.HAudioGlassSurface
import com.haudio.core.designsystem.components.HAudioTopBar
import com.haudio.core.designsystem.components.haudioConstrainedContentWidth
import com.haudio.core.designsystem.theme.HAudioShapeTokens
import com.haudio.core.designsystem.theme.previewSwatchColor
import com.haudio.core.model.AccentPalette
import com.haudio.core.model.AudioOutputMode
import com.haudio.core.model.ReplayGainMode
import com.haudio.core.model.ShortTrackFilter
import com.haudio.core.model.ThemeMode
import com.haudio.core.model.UserPreferences
import com.haudio.core.model.VisualStyle

@Composable
public fun SettingsRoute(
    appVersionName: String,
    appVersionCode: Int,
    onBackClick: () -> Unit,
    onManageFoldersClick: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenEqualizerClick: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SettingsScreen(
        state = state,
        appVersionName = appVersionName,
        appVersionCode = appVersionCode,
        onIntent = viewModel::onIntent,
        onBackClick = onBackClick,
        onManageFoldersClick = onManageFoldersClick,
        onOpenEqualizerClick = onOpenEqualizerClick,
        modifier = modifier,
    )
}

@Composable
public fun SettingsScreen(
    state: SettingsUiState,
    appVersionName: String,
    appVersionCode: Int,
    onIntent: (SettingsUiIntent) -> Unit,
    onBackClick: () -> Unit,
    onManageFoldersClick: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenEqualizerClick: () -> Unit = {},
) {
    val prefs = state.preferences

    HAudioGlassScaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            HAudioTopBar(
                title = "Настройки",
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Назад",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "appearance") {
                SettingsSectionCard(title = "Оформление и стиль") {
                    SettingLabel(text = "Стиль интерфейса")
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val styles = VisualStyle.entries
                        styles.forEachIndexed { index, style ->
                            SegmentedButton(
                                selected = prefs.visualStyle == style,
                                onClick = { onIntent(SettingsUiIntent.SetVisualStyle(style)) },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = styles.size),
                                icon = {},
                                label = {
                                    Text(
                                        text = when (style) {
                                            VisualStyle.MATERIAL_3 -> "Material 3"
                                            VisualStyle.LIQUID_GLASS -> "Liquid Glass"
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }

                    SettingLabel(text = "Тема")
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val modes = ThemeMode.entries
                        modes.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = prefs.themeMode == mode,
                                onClick = { onIntent(SettingsUiIntent.SetThemeMode(mode)) },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                                icon = {},
                                label = {
                                    Text(
                                        text = when (mode) {
                                            ThemeMode.SYSTEM -> "Системная"
                                            ThemeMode.LIGHT -> "Светлая"
                                            ThemeMode.DARK -> "Темная"
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }

                    SwitchSettingRow(
                        title = "AMOLED Черный",
                        subtitle = "Чистый черный фон (#000000) в темной теме",
                        checked = prefs.amoledBlack,
                        onCheckedChange = { onIntent(SettingsUiIntent.SetAmoledBlack(it)) },
                    )

                    SettingLabel(text = "Цветовая схема")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AccentPalette.entries.forEach { palette ->
                            AccentPaletteSwatch(
                                palette = palette,
                                selected = prefs.accentPalette == palette,
                                onClick = { onIntent(SettingsUiIntent.SetAccentPalette(palette)) },
                            )
                        }
                    }

                    SettingLabel(text = "Сетка плейлистов (колонки)")
                    val columns = listOf(2, 3, 4)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        columns.forEachIndexed { index, count ->
                            SegmentedButton(
                                selected = prefs.playlistGridColumns == count,
                                onClick = { onIntent(SettingsUiIntent.SetPlaylistGridColumns(count)) },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = columns.size),
                                icon = {},
                                label = { Text("$count", maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                }
            }

            item(key = "library") {
                SettingsSectionCard(title = "Библиотека и сканирование") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onManageFoldersClick)
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Папки сканирования",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = "Управление SAF-директориями и локальными папками",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    SettingLabel(text = "Скрывать короткие аудиофайлы")
                    val filters = ShortTrackFilter.entries
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        filters.forEachIndexed { index, filter ->
                            SegmentedButton(
                                selected = prefs.shortTrackFilter == filter,
                                onClick = { onIntent(SettingsUiIntent.SetShortTrackFilter(filter)) },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = filters.size),
                                icon = {},
                                label = {
                                    Text(
                                        text = when (filter) {
                                            ShortTrackFilter.OFF -> "Выкл"
                                            ShortTrackFilter.UNDER_15_SEC -> "<15с"
                                            ShortTrackFilter.UNDER_30_SEC -> "<30с"
                                            ShortTrackFilter.UNDER_60_SEC -> "<60с"
                                        },
                                        maxLines = 1,
                                    )
                                },
                            )
                        }
                    }

                    SwitchSettingRow(
                        title = "Автосканирование при запуске",
                        subtitle = "Автоматически проверять изменения при открытии",
                        checked = prefs.autoScanOnLaunch,
                        onCheckedChange = { onIntent(SettingsUiIntent.SetAutoScanOnLaunch(it)) },
                    )
                }
            }

            item(key = "audio") {
                SettingsSectionCard(title = "Аудио и вывод") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenEqualizerClick)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Equalizer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Эквалайзер и DSP",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "20-полосный GEQ, пресеты, Preamp, Limiter и баланс",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    SettingLabel(text = "Режим вывода по умолчанию")
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AudioOutputMode.entries.forEach { mode ->
                            OutputModeOptionRow(
                                mode = mode,
                                selected = prefs.audioOutputMode == mode,
                                onClick = { onIntent(SettingsUiIntent.SetAudioOutputMode(mode)) },
                            )
                        }
                    }

                    SwitchSettingRow(
                        title = "Автопауза при отключении наушников / Bluetooth",
                        subtitle = "Мгновенная пауза при отключении аудиоустройства",
                        checked = prefs.pauseOnDisconnect,
                        onCheckedChange = { onIntent(SettingsUiIntent.SetPauseOnDisconnect(it)) },
                    )

                    SwitchSettingRow(
                        title = "Gapless playback (без пауз)",
                        subtitle = "Непрерывное воспроизведение между треками",
                        checked = prefs.gaplessPlayback,
                        onCheckedChange = { onIntent(SettingsUiIntent.SetGaplessPlayback(it)) },
                    )

                    SettingLabel(
                        text = if (prefs.crossfadeMs <= 0) {
                            "Crossfade: Выкл"
                        } else {
                            "Crossfade: ${prefs.crossfadeMs / 1000} с"
                        },
                    )
                    Slider(
                        value = prefs.crossfadeMs.toFloat(),
                        onValueChange = { raw ->
                            val snapped = (raw / 1000f).toInt() * 1000
                            onIntent(SettingsUiIntent.SetCrossfadeMs(snapped))
                        },
                        valueRange = 0f..UserPreferences.MAX_CROSSFADE_MS.toFloat(),
                        steps = 11,
                    )

                    SettingLabel(text = "ReplayGain")
                    val rgModes = ReplayGainMode.entries
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        rgModes.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = prefs.replayGainMode == mode,
                                onClick = { onIntent(SettingsUiIntent.SetReplayGainMode(mode)) },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = rgModes.size),
                                icon = {},
                                label = {
                                    Text(
                                        text = when (mode) {
                                            ReplayGainMode.OFF -> "Выкл"
                                            ReplayGainMode.TRACK -> "Трек"
                                            ReplayGainMode.ALBUM -> "Альбом"
                                            ReplayGainMode.AUTO -> "Авто"
                                        },
                                        maxLines = 1,
                                    )
                                },
                            )
                        }
                    }

                    if (prefs.replayGainMode != ReplayGainMode.OFF) {
                        SettingLabel(
                            text = "ReplayGain Preamp (без тега): ${String.format(java.util.Locale.US, "%+.1f дБ", prefs.replayGainPreampDb)}",
                        )
                        Slider(
                            value = prefs.replayGainPreampDb,
                            onValueChange = { onIntent(SettingsUiIntent.SetReplayGainPreampDb(it)) },
                            valueRange = -12f..12f,
                        )
                    }
                }
            }

            item(key = "about") {
                SettingsSectionCard(title = "О приложении") {
                    AboutInfoRow(label = "Приложение", value = "hAudio")
                    AboutInfoRow(label = "Версия", value = "$appVersionName ($appVersionCode)")
                    AboutInfoRow(
                        label = "Активный движок",
                        value = when (prefs.audioOutputMode) {
                            AudioOutputMode.SYSTEM -> "Media3 ExoPlayer / Oboe"
                            AudioOutputMode.BIT_PERFECT -> "Bit-Perfect (подготовка Oboe/AudioMixer)"
                            AudioOutputMode.DIRECT_USB_DAC -> "Direct USB DAC (нативный UAC)"
                        },
                    )
                    AboutInfoRow(
                        label = "Стиль интерфейса",
                        value = when (prefs.visualStyle) {
                            VisualStyle.MATERIAL_3 -> "Material Design 3"
                            VisualStyle.LIQUID_GLASS -> "Liquid Glass"
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    HAudioGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .haudioConstrainedContentWidth(),
        shape = HAudioShapeTokens.SectionCard,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
private fun SettingLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun AccentPaletteSwatch(
    palette: AccentPalette,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val label = when (palette) {
        AccentPalette.DYNAMIC -> "Material You"
        AccentPalette.COBALT -> "Cobalt"
        AccentPalette.EMERALD -> "Emerald"
        AccentPalette.AMBER -> "Amber"
        AccentPalette.CRIMSON -> "Crimson"
        AccentPalette.VIOLET -> "Violet"
        AccentPalette.MONOCHROME -> "Mono"
    }
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .then(
                    if (selected) {
                        Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    } else {
                        Modifier
                    },
                )
                .padding(3.dp)
                .clip(CircleShape)
                .background(palette.previewSwatchColor()),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun OutputModeOptionRow(
    mode: AudioOutputMode,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val (title, subtitle) = when (mode) {
        AudioOutputMode.SYSTEM -> {
            "Системный (Media3/Oboe)" to "Стандартный вывод Android через Media3 и Oboe"
        }

        AudioOutputMode.BIT_PERFECT -> {
            "Bit-Perfect (Android 14+)" to "Применяется нативным C++ движком при прямом выводе без микшера"
        }

        AudioOutputMode.DIRECT_USB_DAC -> {
            "Direct USB DAC" to "Применяется нативным UAC 1.0/2.0 драйвером при подключении внешнего ЦАП"
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.4f)
                },
            )
            .then(
                if (selected) {
                    Modifier.border(
                        width = 1.5.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(14.dp),
                    )
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AboutInfoRow(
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
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
