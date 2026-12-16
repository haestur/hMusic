package com.haudio.feature.dsp

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.haudio.core.audioengine.AudioEngineController
import com.haudio.core.model.DspSettings
import com.haudio.core.model.EqPreset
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

@Immutable
public data class EqualizerUiState(
    public val settings: DspSettings = DspSettings(),
    public val presets: ImmutableList<EqPreset> = DspSettings.BUILT_IN_PRESETS,
    public val showSavePresetDialog: Boolean = false,
    public val presetToDelete: EqPreset? = null,
)

public sealed interface EqualizerUiIntent {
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
}

@HiltViewModel
public class EqualizerViewModel @Inject constructor(
    private val dspPreferencesRepository: DspPreferencesRepository,
    private val audioEngineController: AudioEngineController,
) : ViewModel() {

    private val dialogState = MutableStateFlow(DialogState())

    public val uiState: StateFlow<EqualizerUiState> = combine(
        dspPreferencesRepository.dspSettings,
        dspPreferencesRepository.customPresets,
        dialogState,
    ) { settings, customPresets, dialogs ->
        val normalized = DataStoreDspPreferencesRepository.normalizeSettings(settings)
        audioEngineController.applyDspSettings(normalized)
        EqualizerUiState(
            settings = normalized,
            presets = (DspSettings.BUILT_IN_PRESETS + customPresets).toImmutableList(),
            showSavePresetDialog = dialogs.showSavePresetDialog,
            presetToDelete = dialogs.presetToDelete,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = EqualizerUiState(),
    )

    public fun onIntent(intent: EqualizerUiIntent) {
        when (intent) {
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

            EqualizerUiIntent.OpenSavePresetDialog -> dialogState.update {
                it.copy(showSavePresetDialog = true)
            }

            EqualizerUiIntent.DismissSavePresetDialog -> dialogState.update {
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
                    dialogState.update { it.copy(showSavePresetDialog = false) }
                }
            }

            is EqualizerUiIntent.RequestDeletePreset -> {
                if (intent.preset.isBuiltIn) return
                dialogState.update { it.copy(presetToDelete = intent.preset) }
            }

            EqualizerUiIntent.DismissDeletePresetDialog -> dialogState.update {
                it.copy(presetToDelete = null)
            }

            is EqualizerUiIntent.ConfirmDeletePreset -> {
                viewModelScope.launch {
                    dspPreferencesRepository.deleteCustomPreset(intent.name)
                    dialogState.update { it.copy(presetToDelete = null) }
                }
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

    private data class DialogState(
        val showSavePresetDialog: Boolean = false,
        val presetToDelete: EqPreset? = null,
    )
}
