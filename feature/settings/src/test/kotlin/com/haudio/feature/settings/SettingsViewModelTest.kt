package com.haudio.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.haudio.core.model.AccentPalette
import com.haudio.core.model.AudioOutputMode
import com.haudio.core.model.ReplayGainMode
import com.haudio.core.model.ShortTrackFilter
import com.haudio.core.model.UserPreferences
import com.haudio.core.model.VisualStyle
import com.haudio.core.source.api.UserPreferencesRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val viewModelStore = ViewModelStore()
    private val preferencesFlow = MutableStateFlow(UserPreferences())
    private val repository: UserPreferencesRepository = mockk(relaxed = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { repository.preferences } returns preferencesFlow
    }

    @AfterEach
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `reflects preferences updates and delegates intents to repository`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            var state = awaitItem()
            if (!state.isLoaded) {
                state = awaitItem()
            }
            assertTrue(state.isLoaded)
            assertEquals(VisualStyle.MATERIAL_3, state.preferences.visualStyle)

            preferencesFlow.value = state.preferences.copy(
                visualStyle = VisualStyle.LIQUID_GLASS,
                accentPalette = AccentPalette.VIOLET,
                playlistGridColumns = 3,
            )

            val updated = awaitItem()
            assertEquals(VisualStyle.LIQUID_GLASS, updated.preferences.visualStyle)
            assertEquals(AccentPalette.VIOLET, updated.preferences.accentPalette)
            assertEquals(3, updated.preferences.playlistGridColumns)

            viewModel.onIntent(SettingsUiIntent.SetShortTrackFilter(ShortTrackFilter.UNDER_60_SEC))
            viewModel.onIntent(SettingsUiIntent.SetAudioOutputMode(AudioOutputMode.BIT_PERFECT))
            viewModel.onIntent(SettingsUiIntent.SetPauseOnDisconnect(false))
            viewModel.onIntent(SettingsUiIntent.SetCrossfadeMs(4_000))
            viewModel.onIntent(SettingsUiIntent.SetReplayGainMode(ReplayGainMode.AUTO))
            viewModel.onIntent(SettingsUiIntent.SetReplayGainPreampDb(2.5f))

            coVerify(exactly = 1) { repository.setShortTrackFilter(ShortTrackFilter.UNDER_60_SEC) }
            coVerify(exactly = 1) { repository.setAudioOutputMode(AudioOutputMode.BIT_PERFECT) }
            coVerify(exactly = 1) { repository.setPauseOnDisconnect(false) }
            coVerify(exactly = 1) { repository.setCrossfadeMs(4_000) }
            coVerify(exactly = 1) { repository.setReplayGainMode(ReplayGainMode.AUTO) }
            coVerify(exactly = 1) { repository.setReplayGainPreampDb(2.5f) }

            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createViewModel(): SettingsViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = SettingsViewModel(
                preferencesRepository = repository,
                ioDispatcher = testDispatcher,
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)[SettingsViewModel::class.java]
    }
}
