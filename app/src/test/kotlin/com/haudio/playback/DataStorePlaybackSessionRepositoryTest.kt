package com.haudio.playback

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.haudio.core.model.PlaybackSessionSnapshot
import com.haudio.core.model.RepeatMode
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

class DataStorePlaybackSessionRepositoryTest {

    @Test
    fun `persists and restores queue order track index position and modes`() = runTest {
        val tempDir = Files.createTempDirectory("haudio_session_test").toFile()
        try {
            val file = File(tempDir, "session.preferences_pb")
            val dataStore = PreferenceDataStoreFactory.create(
                scope = TestScope(UnconfinedTestDispatcher()),
                produceFile = { file },
            )
            val repository = DataStorePlaybackSessionRepository(dataStore)

            assertNull(repository.loadSnapshot())

            val expected = PlaybackSessionSnapshot(
                queueTrackIds = listOf("ms_10", "ms_20", "saf_99"),
                currentIndex = 1,
                positionMs = 84_500L,
                repeatMode = RepeatMode.ALL,
                shuffleEnabled = true,
            )
            repository.saveSnapshot(expected)

            val restored = repository.loadSnapshot()
            assertNotNull(restored)
            assertEquals(expected, restored)

            repository.clearSnapshot()
            assertNull(repository.loadSnapshot())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
