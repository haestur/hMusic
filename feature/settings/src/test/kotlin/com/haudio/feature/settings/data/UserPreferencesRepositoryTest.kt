package com.haudio.feature.settings.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.turbine.test
import com.haudio.core.model.AccentPalette
import com.haudio.core.model.AudioOutputMode
import com.haudio.core.model.ReplayGainMode
import com.haudio.core.model.ShortTrackFilter
import com.haudio.core.model.ThemeMode
import com.haudio.core.model.UserPreferences
import com.haudio.core.model.VisualStyle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class UserPreferencesRepositoryTest {

    @TempDir
    lateinit var tempDir: File

    @Test
    fun `emits defaults and persists updated appearance and playback preferences`() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempDir, "test_prefs.preferences_pb") },
        )
        val repository = DataStoreUserPreferencesRepository(dataStore)

        repository.preferences.test {
            val initial = awaitItem()
            assertEquals(UserPreferences(), initial)

            repository.setVisualStyle(VisualStyle.LIQUID_GLASS)
            repository.setThemeMode(ThemeMode.DARK)
            repository.setAmoledBlack(true)
            repository.setAccentPalette(AccentPalette.EMERALD)
            repository.setPlaylistGridColumns(4)
            repository.setShortTrackFilter(ShortTrackFilter.UNDER_30_SEC)
            repository.setAutoScanOnLaunch(false)
            repository.setAudioOutputMode(AudioOutputMode.DIRECT_USB_DAC)
            repository.setPauseOnDisconnect(false)
            repository.setGaplessPlayback(false)
            repository.setReplayGainMode(ReplayGainMode.ALBUM)

            var latest = awaitItem()
            while (latest.replayGainMode != ReplayGainMode.ALBUM) {
                latest = awaitItem()
            }

            assertEquals(VisualStyle.LIQUID_GLASS, latest.visualStyle)
            assertEquals(ThemeMode.DARK, latest.themeMode)
            assertTrue(latest.amoledBlack)
            assertEquals(AccentPalette.EMERALD, latest.accentPalette)
            assertEquals(4, latest.playlistGridColumns)
            assertEquals(ShortTrackFilter.UNDER_30_SEC, latest.shortTrackFilter)
            assertFalse(latest.autoScanOnLaunch)
            assertEquals(AudioOutputMode.DIRECT_USB_DAC, latest.audioOutputMode)
            assertFalse(latest.pauseOnDisconnect)
            assertFalse(latest.gaplessPlayback)
            assertEquals(ReplayGainMode.ALBUM, latest.replayGainMode)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `clamps playlist grid columns within supported bounds`() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempDir, "clamp_prefs.preferences_pb") },
        )
        val repository = DataStoreUserPreferencesRepository(dataStore)

        repository.preferences.test {
            awaitItem()

            repository.setPlaylistGridColumns(99)
            assertEquals(UserPreferences.MAX_PLAYLIST_COLUMNS, awaitItem().playlistGridColumns)

            repository.setPlaylistGridColumns(1)
            assertEquals(UserPreferences.MIN_PLAYLIST_COLUMNS, awaitItem().playlistGridColumns)

            cancelAndIgnoreRemainingEvents()
        }
    }
}
