package com.haudio.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.haudio.core.audioengine.AudioEngineController
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.PlaybackState
import com.haudio.core.model.RepeatMode
import com.haudio.core.model.SignalPath
import com.haudio.core.model.SleepTimerState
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
class PlayerViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val viewModelStore = ViewModelStore()
    private val playbackStateFlow = MutableStateFlow(PlaybackState())
    private val sleepTimerStateFlow = MutableStateFlow(SleepTimerState())
    private val playbackController: PlaybackController = mockk(relaxed = true)
    private val audioEngineController: AudioEngineController = mockk(relaxed = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { playbackController.state } returns playbackStateFlow
        every { playbackController.sleepTimerState } returns sleepTimerStateFlow
        every { audioEngineController.currentSignalPath() } returns SignalPath(
            sourceDescription = "FLAC",
            dspStages = emptyList(),
            outputDescription = "Media3",
            isBitPerfect = false,
        )
    }

    @AfterEach
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `synchronizes playback state and forwards transport intents`() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        val track = AudioTrack(
            id = "track-1",
            uri = "content://1",
            filePath = "/Music/song.flac",
            title = "Song",
            artist = "Artist",
            album = "Album",
            durationMs = 200_000L,
            sampleRateHz = 96_000,
            bitDepth = 24,
            format = "FLAC",
        )

        viewModel.uiState.test {
            val initial = awaitItem()
            assertFalse(initial.playbackState.isPlaying)

            playbackStateFlow.value = PlaybackState(
                currentTrack = track,
                queue = listOf(track),
                currentIndex = 0,
                isPlaying = true,
                positionMs = 45_000L,
                durationMs = 200_000L,
                repeatMode = RepeatMode.ALL,
                shuffleEnabled = true,
            )

            val updated = awaitItem()
            assertEquals("Song", updated.playbackState.currentTrack?.title)
            assertTrue(updated.playbackState.isPlaying)
            assertEquals(RepeatMode.ALL, updated.playbackState.repeatMode)

            viewModel.onIntent(PlayerUiIntent.SetQueueSheetVisible(true))
            assertTrue(awaitItem().showQueueSheet)

            viewModel.onIntent(PlayerUiIntent.TogglePlayPause)
            viewModel.onIntent(PlayerUiIntent.SeekTo(60_000L))
            viewModel.onIntent(PlayerUiIntent.SkipNext)
            viewModel.onIntent(PlayerUiIntent.SkipPrevious)
            viewModel.onIntent(PlayerUiIntent.ToggleShuffle)
            viewModel.onIntent(PlayerUiIntent.CycleRepeatMode)
            viewModel.onIntent(PlayerUiIntent.PlayFromQueueIndex(0))
            viewModel.onIntent(PlayerUiIntent.RemoveFromQueue(0))
            viewModel.onIntent(PlayerUiIntent.SetSleepTimer(900_000L))
            viewModel.onIntent(PlayerUiIntent.SetSleepAfterCurrentTrack(true))

            verify(exactly = 1) { playbackController.playPause() }
            verify(exactly = 1) { playbackController.seekTo(60_000L) }
            verify(exactly = 1) { playbackController.skipNext() }
            verify(exactly = 1) { playbackController.skipPrevious() }
            verify(exactly = 1) { playbackController.toggleShuffle() }
            verify(exactly = 1) { playbackController.cycleRepeatMode() }
            verify(exactly = 1) { playbackController.playFromQueueIndex(0) }
            verify(exactly = 1) { playbackController.removeFromQueue(0) }
            verify(exactly = 1) { playbackController.setSleepTimer(900_000L) }
            verify(exactly = 1) { playbackController.setSleepAfterCurrentTrack(true) }

            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createViewModel(): PlayerViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = PlayerViewModel(
                playbackController = playbackController,
                audioEngineController = audioEngineController,
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)[PlayerViewModel::class.java]
    }
}
