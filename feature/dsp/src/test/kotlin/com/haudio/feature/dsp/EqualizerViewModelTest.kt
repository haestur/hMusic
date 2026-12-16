package com.haudio.feature.dsp

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.haudio.core.audioengine.AudioEngineController
import com.haudio.core.audioengine.UsbDacManager
import com.haudio.core.model.DspSettings
import com.haudio.core.model.EqPreset
import com.haudio.core.source.api.DspPreferencesRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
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
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EqualizerViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val viewModelStore = ViewModelStore()
    private val settingsFlow = MutableStateFlow(DspSettings())
    private val customPresetsFlow = MutableStateFlow<List<EqPreset>>(emptyList())

    private val repository: DspPreferencesRepository = mockk(relaxed = true)
    private val audioEngineController: AudioEngineController = mockk(relaxed = true)
    private val usbDacManager: UsbDacManager = mockk(relaxed = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { repository.dspSettings } returns settingsFlow
        every { repository.customPresets } returns customPresetsFlow

        coEvery { repository.updateSettings(any()) } coAnswers {
            val transform = firstArg<(DspSettings) -> DspSettings>()
            settingsFlow.value = transform(settingsFlow.value)
        }
        coEvery { repository.saveCustomPreset(any()) } coAnswers {
            val preset = firstArg<EqPreset>()
            customPresetsFlow.value = customPresetsFlow.value.filterNot {
                it.name.equals(preset.name, ignoreCase = true)
            } + preset
        }
        coEvery { repository.deleteCustomPreset(any()) } coAnswers {
            val name = firstArg<String>()
            customPresetsFlow.value = customPresetsFlow.value.filterNot {
                it.name.equals(name, ignoreCase = true)
            }
        }
    }

    @AfterEach
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `switches presets modifies band gain with half-db snapping and resets to flat`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            val initial = awaitItem()
            assertEquals(DspSettings.FLAT_PRESET_NAME, initial.settings.activePresetName)
            assertEquals(8, initial.presets.size)

            val rockPreset = DspSettings.BUILT_IN_PRESETS.first { it.name == "Rock" }
            viewModel.onIntent(EqualizerUiIntent.SelectPreset(rockPreset))

            val afterPreset = awaitItem()
            assertEquals("Rock", afterPreset.settings.activePresetName)
            assertEquals(rockPreset.gainsDb, afterPreset.settings.bandGainsDb)

            viewModel.onIntent(EqualizerUiIntent.SetEqEnabled(true))
            val afterEnable = awaitItem()
            assertTrue(afterEnable.settings.eqEnabled)

            viewModel.onIntent(EqualizerUiIntent.SetBandGain(bandIndex = 3, gainDb = 4.3f))
            val afterBand = awaitItem()
            assertEquals(4.5f, afterBand.settings.bandGainsDb[3])
            assertEquals("Custom", afterBand.settings.activePresetName)

            viewModel.onIntent(EqualizerUiIntent.ResetToFlat)
            val afterReset = awaitItem()
            assertEquals(DspSettings.FLAT_PRESET_NAME, afterReset.settings.activePresetName)
            assertEquals(DspSettings.FLAT_BAND_GAINS, afterReset.settings.bandGainsDb)
            assertEquals(0f, afterReset.settings.preampDb)

            verify(atLeast = 1) { audioEngineController.applyDspSettings(any()) }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `saves and deletes custom preset and handles preamp limiter balance`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            awaitItem()

            viewModel.onIntent(EqualizerUiIntent.SetPreamp(-2.7f))
            assertEquals(-2.5f, awaitItem().settings.preampDb)

            viewModel.onIntent(EqualizerUiIntent.SetLimiterEnabled(false))
            assertFalse(awaitItem().settings.limiterEnabled)

            viewModel.onIntent(EqualizerUiIntent.SetBalance(0.45f))
            assertEquals(0.45f, awaitItem().settings.balance)

            viewModel.onIntent(EqualizerUiIntent.OpenSavePresetDialog)
            assertTrue(awaitItem().showSavePresetDialog)

            viewModel.onIntent(EqualizerUiIntent.SaveCustomPreset("My Night EQ"))
            var latest = awaitItem()
            while (latest.showSavePresetDialog || latest.presets.none { it.name == "My Night EQ" }) {
                latest = awaitItem()
            }
            assertEquals("My Night EQ", latest.settings.activePresetName)
            assertEquals(9, latest.presets.size)
            coVerify(exactly = 1) { repository.saveCustomPreset(match { it.name == "My Night EQ" }) }

            val custom = latest.presets.first { it.name == "My Night EQ" }
            viewModel.onIntent(EqualizerUiIntent.RequestDeletePreset(custom))
            val withDeleteDialog = awaitItem()
            assertEquals("My Night EQ", withDeleteDialog.presetToDelete?.name)

            viewModel.onIntent(EqualizerUiIntent.ConfirmDeletePreset("My Night EQ"))
            var afterDelete = awaitItem()
            while (afterDelete.presetToDelete != null || afterDelete.presets.any { it.name == "My Night EQ" }) {
                afterDelete = awaitItem()
            }
            assertEquals(8, afterDelete.presets.size)
            coVerify(exactly = 1) { repository.deleteCustomPreset("My Night EQ") }

            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createViewModel(): EqualizerViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = EqualizerViewModel(
                dspPreferencesRepository = repository,
                audioEngineController = audioEngineController,
                usbDacManager = usbDacManager,
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)[EqualizerViewModel::class.java]
    }
}
