package com.haudio.feature.dsp

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.haudio.core.audioengine.AudioEngineController
import com.haudio.core.audioengine.AutoEqParser
import com.haudio.core.audioengine.ConnectedOutputRoute
import com.haudio.core.audioengine.UsbDacManager
import com.haudio.core.model.DeviceEqProfile
import com.haudio.core.model.DspSettings
import com.haudio.core.model.EqFilterType
import com.haudio.core.model.EqPreset
import com.haudio.core.model.PeqBand
import com.haudio.core.source.api.DspPreferencesRepository
import com.haudio.feature.dsp.data.DataStoreDspPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

public enum class EqualizerTab {
    GEQ,
    PEQ,
    EFFECTS,
}

@Immutable
public data class EqualizerUiState(
    public val settings: DspSettings = DspSettings(),
    public val presets: ImmutableList<EqPreset> = DspSettings.BUILT_IN_PRESETS,
    public val selectedTab: EqualizerTab = EqualizerTab.GEQ,
    public val activeOutputRoute: ConnectedOutputRoute? = null,
    public val autoEqImportMessage: String? = null,
    public val showSavePresetDialog: Boolean = false,
    public val presetToDelete: EqPreset? = null,
)

public sealed interface EqualizerUiIntent {
    public data class SelectTab(public val tab: EqualizerTab) : EqualizerUiIntent
    public data class SetEqEnabled(public val enabled: Boolean) : EqualizerUiIntent
    public data class SetBandGain(public val bandIndex: Int, public val gainDb: Float) : EqualizerUiIntent
    public data class SetPreamp(public val preampDb: Float) : EqualizerUiIntent
    public data class SetLimiterEnabled(public val enabled: Boolean) : EqualizerUiIntent
    public data class SetBalance(public val balance: Float) : EqualizerUiIntent
    public data class SelectPreset(public val preset: EqPreset) : EqualizerUiIntent
    public data object ResetToFlat : EqualizerUiIntent
    public data object OpenSavePresetDialog : EqualizerUiIntent
    public data object DismissSavePresetDialog : EqualizerUiIntent
    public data class SaveCustomPreset(public val name: String) : EqualizerUiIntent
    public data class RequestDeletePreset(public val preset: EqPreset) : EqualizerUiIntent
    public data object DismissDeletePresetDialog : EqualizerUiIntent
    public data class ConfirmDeletePreset(public val name: String) : EqualizerUiIntent

    // PEQ + AutoEQ + Effects + Device Profiles
    public data class SetPeqEnabled(public val enabled: Boolean) : EqualizerUiIntent
    public data object AddPeqBand : EqualizerUiIntent
    public data class RemovePeqBand(public val index: Int) : EqualizerUiIntent
    public data class UpdatePeqBand(
        public val index: Int,
        public val frequencyHz: Float? = null,
        public val gainDb: Float? = null,
        public val qFactor: Float? = null,
        public val filterType: EqFilterType? = null,
        public val enabled: Boolean? = null,
    ) : EqualizerUiIntent

    public data class ImportAutoEqText(public val rawText: String) : EqualizerUiIntent
    public data object ClearImportMessage : EqualizerUiIntent
    public data class SetCrossfeedEnabled(public val enabled: Boolean) : EqualizerUiIntent
    public data class SetCrossfeedLevel(public val level: Float) : EqualizerUiIntent
    public data class SetPlaybackSpeed(public val speed: Float) : EqualizerUiIntent
    public data class SetPitchSemitones(public val semitones: Float) : EqualizerUiIntent
    public data object ResetSpeedAndPitch : EqualizerUiIntent
    public data object BindCurrentToActiveDevice : EqualizerUiIntent
    public data class DeleteDeviceProfile(public val deviceKey: String) : EqualizerUiIntent
    public data object RefreshOutputRoute : EqualizerUiIntent
}

@HiltViewModel
public class EqualizerViewModel @Inject constructor(
    private val dspPreferencesRepository: DspPreferencesRepository,
    private val audioEngineController: AudioEngineController,
    private val usbDacManager: UsbDacManager,
) : ViewModel() {

    private val localUiState = MutableStateFlow(
        LocalUiState(
            activeRoute = runCatching { usbDacManager.resolveActiveOutputRoute() }.getOrNull(),
        ),
    )

    public val uiState: StateFlow<EqualizerUiState> = combine(
        dspPreferencesRepository.dspSettings,
        dspPreferencesRepository.customPresets,
        localUiState,
    ) { settings, customPresets, local ->
        val normalized = DataStoreDspPreferencesRepository.normalizeSettings(settings)
        audioEngineController.applyDspSettings(normalized)
        EqualizerUiState(
            settings = normalized,
            presets = (DspSettings.BUILT_IN_PRESETS + customPresets).toImmutableList(),
            selectedTab = local.selectedTab,
            activeOutputRoute = local.activeRoute,
            autoEqImportMessage = local.autoEqImportMessage,
            showSavePresetDialog = local.showSavePresetDialog,
            presetToDelete = local.presetToDelete,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = EqualizerUiState(),
    )

    public fun onIntent(intent: EqualizerUiIntent) {
        when (intent) {
            is EqualizerUiIntent.SelectTab -> localUiState.update {
                it.copy(selectedTab = intent.tab)
            }

            is EqualizerUiIntent.SetEqEnabled -> updateAndApply {
                it.copy(eqEnabled = intent.enabled)
            }

            is EqualizerUiIntent.SetBandGain -> {
                if (intent.bandIndex !in 0 until DspSettings.BAND_COUNT) return
                val snapped = snapGainDb(intent.gainDb)
                updateAndApply { current ->
                    val nextBands = current.bandGainsDb.toMutableList().apply {
                        while (size < DspSettings.BAND_COUNT) add(0f)
                        this[intent.bandIndex] = snapped
                    }.toImmutableList()
                    current.copy(
                        bandGainsDb = nextBands,
                        activePresetName = DataStoreDspPreferencesRepository.CUSTOM_PRESET_NAME,
                    )
                }
            }

            is EqualizerUiIntent.SetPreamp -> {
                val snapped = snapGainDb(intent.preampDb)
                updateAndApply { it.copy(preampDb = snapped) }
            }

            is EqualizerUiIntent.SetLimiterEnabled -> updateAndApply {
                it.copy(limiterEnabled = intent.enabled)
            }

            is EqualizerUiIntent.SetBalance -> {
                val clamped = intent.balance.coerceIn(-1f, 1f)
                updateAndApply { it.copy(balance = clamped) }
            }

            is EqualizerUiIntent.SelectPreset -> {
                val normalizedBands = DataStoreDspPreferencesRepository.normalizeBandGains(intent.preset.gainsDb)
                updateAndApply { current ->
                    current.copy(
                        bandGainsDb = normalizedBands,
                        activePresetName = intent.preset.name,
                    )
                }
            }

            EqualizerUiIntent.ResetToFlat -> updateAndApply { current ->
                current.copy(
                    preampDb = 0f,
                    balance = 0f,
                    bandGainsDb = DspSettings.FLAT_BAND_GAINS,
                    activePresetName = DspSettings.FLAT_PRESET_NAME,
                )
            }

            EqualizerUiIntent.OpenSavePresetDialog -> localUiState.update {
                it.copy(showSavePresetDialog = true)
            }

            EqualizerUiIntent.DismissSavePresetDialog -> localUiState.update {
                it.copy(showSavePresetDialog = false)
            }

            is EqualizerUiIntent.SaveCustomPreset -> {
                val trimmed = intent.name.trim()
                if (trimmed.isEmpty()) return
                val currentGains = uiState.value.settings.bandGainsDb
                val preset = EqPreset(
                    name = trimmed,
                    gainsDb = currentGains,
                    isBuiltIn = false,
                )
                viewModelScope.launch {
                    dspPreferencesRepository.saveCustomPreset(preset)
                    dspPreferencesRepository.updateSettings { current ->
                        val updated = current.copy(activePresetName = trimmed)
                        audioEngineController.applyDspSettings(updated)
                        updated
                    }
                    localUiState.update { it.copy(showSavePresetDialog = false) }
                }
            }

            is EqualizerUiIntent.RequestDeletePreset -> {
                if (intent.preset.isBuiltIn) return
                localUiState.update { it.copy(presetToDelete = intent.preset) }
            }

            EqualizerUiIntent.DismissDeletePresetDialog -> localUiState.update {
                it.copy(presetToDelete = null)
            }

            is EqualizerUiIntent.ConfirmDeletePreset -> {
                viewModelScope.launch {
                    dspPreferencesRepository.deleteCustomPreset(intent.name)
                    localUiState.update { it.copy(presetToDelete = null) }
                }
            }

            is EqualizerUiIntent.SetPeqEnabled -> updateAndApply {
                it.copy(peqEnabled = intent.enabled)
            }

            EqualizerUiIntent.AddPeqBand -> updateAndApply { current ->
                if (current.peqBands.size >= DspSettings.MAX_PEQ_BANDS) return@updateAndApply current
                val defaultFreq = when (current.peqBands.size) {
                    0 -> 100f
                    1 -> 500f
                    2 -> 2500f
                    else -> 6000f
                }
                val updated = (current.peqBands + PeqBand(frequencyHz = defaultFreq)).toImmutableList()
                current.copy(peqBands = updated, peqEnabled = true)
            }

            is EqualizerUiIntent.RemovePeqBand -> updateAndApply { current ->
                if (intent.index !in current.peqBands.indices) return@updateAndApply current
                val updated = current.peqBands.toMutableList().apply { removeAt(intent.index) }.toImmutableList()
                current.copy(peqBands = updated)
            }

            is EqualizerUiIntent.UpdatePeqBand -> updateAndApply { current ->
                if (intent.index !in current.peqBands.indices) return@updateAndApply current
                val mutable = current.peqBands.toMutableList()
                val existing = mutable[intent.index]
                mutable[intent.index] = existing.copy(
                    frequencyHz = (intent.frequencyHz ?: existing.frequencyHz)
                        .coerceIn(DspSettings.MIN_PEQ_FREQ_HZ, DspSettings.MAX_PEQ_FREQ_HZ),
                    gainDb = snapGainDb(intent.gainDb ?: existing.gainDb),
                    qFactor = (intent.qFactor ?: existing.qFactor)
                        .coerceIn(DspSettings.MIN_Q_FACTOR, DspSettings.MAX_Q_FACTOR),
                    filterType = intent.filterType ?: existing.filterType,
                    enabled = intent.enabled ?: existing.enabled,
                )
                current.copy(peqBands = mutable.toImmutableList())
            }

            is EqualizerUiIntent.ImportAutoEqText -> {
                val parsed = AutoEqParser.parse(intent.rawText)
                if (parsed.bands.isEmpty()) {
                    localUiState.update {
                        it.copy(autoEqImportMessage = "Не удалось найти фильтры AutoEQ в файле")
                    }
                    return
                }
                updateAndApply { current ->
                    current.copy(
                        peqEnabled = true,
                        preampDb = parsed.preampDb,
                        peqBands = parsed.bands.toImmutableList(),
                    )
                }
                localUiState.update {
                    it.copy(
                        selectedTab = EqualizerTab.PEQ,
                        autoEqImportMessage = "Импортировано ${parsed.bands.size} полос AutoEQ",
                    )
                }
            }

            EqualizerUiIntent.ClearImportMessage -> localUiState.update {
                it.copy(autoEqImportMessage = null)
            }

            is EqualizerUiIntent.SetCrossfeedEnabled -> updateAndApply {
                it.copy(crossfeedEnabled = intent.enabled)
            }

            is EqualizerUiIntent.SetCrossfeedLevel -> updateAndApply {
                it.copy(crossfeedLevel = intent.level.coerceIn(0f, 1f))
            }

            is EqualizerUiIntent.SetPlaybackSpeed -> updateAndApply {
                val snapped = (intent.speed * 20f).roundToInt() / 20f
                it.copy(playbackSpeed = snapped.coerceIn(DspSettings.MIN_SPEED, DspSettings.MAX_SPEED))
            }

            is EqualizerUiIntent.SetPitchSemitones -> updateAndApply {
                val snapped = (intent.semitones * 2f).roundToInt() / 2f
                it.copy(pitchSemitones = snapped.coerceIn(DspSettings.MIN_PITCH_SEMITONES, DspSettings.MAX_PITCH_SEMITONES))
            }

            EqualizerUiIntent.ResetSpeedAndPitch -> updateAndApply {
                it.copy(playbackSpeed = 1.0f, pitchSemitones = 0f)
            }

            EqualizerUiIntent.RefreshOutputRoute -> {
                val route = runCatching { usbDacManager.resolveActiveOutputRoute() }.getOrNull()
                localUiState.update { it.copy(activeOutputRoute = route) }
            }

            EqualizerUiIntent.BindCurrentToActiveDevice -> {
                val route = runCatching { usbDacManager.resolveActiveOutputRoute() }.getOrNull() ?: return
                localUiState.update { it.copy(activeOutputRoute = route) }
                updateAndApply { current ->
                    val newProfile = DeviceEqProfile(
                        deviceKey = route.deviceKey,
                        deviceLabel = route.displayName,
                        eqEnabled = current.eqEnabled,
                        peqEnabled = current.peqEnabled,
                        activePresetName = current.activePresetName,
                        bandGainsDb = current.bandGainsDb,
                        peqBands = current.peqBands,
                    )
                    val updatedProfiles = (
                        current.deviceProfiles.filterNot { it.deviceKey == route.deviceKey } + newProfile
                        ).toImmutableList()
                    current.copy(deviceProfiles = updatedProfiles)
                }
            }

            is EqualizerUiIntent.DeleteDeviceProfile -> updateAndApply { current ->
                current.copy(
                    deviceProfiles = current.deviceProfiles
                        .filterNot { it.deviceKey == intent.deviceKey }
                        .toImmutableList(),
                )
            }
        }
    }

    private fun updateAndApply(transform: (DspSettings) -> DspSettings) {
        viewModelScope.launch {
            dspPreferencesRepository.updateSettings { current ->
                val updated = DataStoreDspPreferencesRepository.normalizeSettings(transform(current))
                audioEngineController.applyDspSettings(updated)
                updated
            }
        }
    }

    private fun snapGainDb(rawDb: Float): Float {
        if (!rawDb.isFinite()) return 0f
        val clamped = rawDb.coerceIn(DspSettings.MIN_GAIN_DB, DspSettings.MAX_GAIN_DB)
        return (clamped / DspSettings.GAIN_STEP_DB).roundToInt() * DspSettings.GAIN_STEP_DB
    }

    private data class LocalUiState(
        val selectedTab: EqualizerTab = EqualizerTab.GEQ,
        val activeRoute: ConnectedOutputRoute? = null,
        val autoEqImportMessage: String? = null,
        val showSavePresetDialog: Boolean = false,
        val presetToDelete: EqPreset? = null,
    )
}
