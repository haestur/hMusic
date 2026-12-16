package com.haudio.feature.dsp.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.turbine.test
import com.haudio.core.model.DspSettings
import com.haudio.core.model.EqPreset
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class DspPreferencesRepositoryTest {

    @TempDir
    lateinit var tempDir: File

    @Test
    fun `persists dsp settings and clamps values within safe range`() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempDir, "dsp_prefs.preferences_pb") },
        )
        val repository = DataStoreDspPreferencesRepository(dataStore)

        repository.dspSettings.test {
            val initial = awaitItem()
            assertEquals(DspSettings(), initial)
            assertEquals(DspSettings.BAND_COUNT, initial.bandGainsDb.size)

            repository.updateSettings { current ->
                current.copy(
                    eqEnabled = true,
                    preampDb = 42f,
                    limiterEnabled = false,
                    balance = -3.5f,
                    bandGainsDb = List(DspSettings.BAND_COUNT) { idx ->
                        if (idx == 0) 99f else if (idx == 1) -99f else 2.5f
                    }.toImmutableList(),
                    activePresetName = "Bass Boost",
                )
            }

            val updated = awaitItem()
            assertTrue(updated.eqEnabled)
            assertEquals(DspSettings.MAX_GAIN_DB, updated.preampDb)
            assertFalse(updated.limiterEnabled)
            assertEquals(-1f, updated.balance)
            assertEquals(DspSettings.MAX_GAIN_DB, updated.bandGainsDb[0])
            assertEquals(DspSettings.MIN_GAIN_DB, updated.bandGainsDb[1])
            assertEquals(2.5f, updated.bandGainsDb[2])
            assertEquals("Bass Boost", updated.activePresetName)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `saves overwrites and deletes custom presets cleanly`() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempDir, "dsp_presets.preferences_pb") },
        )
        val repository = DataStoreDspPreferencesRepository(dataStore)

        repository.customPresets.test {
            assertEquals(emptyList<EqPreset>(), awaitItem())

            val customGains = List(DspSettings.BAND_COUNT) { 3.5f }.toImmutableList()
            repository.saveCustomPreset(EqPreset(name = "Studio", gainsDb = customGains))

            val savedList = awaitItem()
            assertEquals(1, savedList.size)
            assertEquals("Studio", savedList.first().name)
            assertFalse(savedList.first().isBuiltIn)
            assertEquals(3.5f, savedList.first().gainsDb[0])

            val updatedGains = List(DspSettings.BAND_COUNT) { 5.0f }.toImmutableList()
            repository.saveCustomPreset(EqPreset(name = "Studio", gainsDb = updatedGains))
            val overwrittenList = awaitItem()
            assertEquals(1, overwrittenList.size)
            assertEquals(5.0f, overwrittenList.first().gainsDb[0])

            repository.updateSettings { it.copy(activePresetName = "Studio") }
            repository.deleteCustomPreset("Studio")

            var afterDelete = awaitItem()
            while (afterDelete.isNotEmpty()) {
                afterDelete = awaitItem()
            }
            assertEquals(emptyList<EqPreset>(), afterDelete)
            cancelAndIgnoreRemainingEvents()
        }

        repository.dspSettings.test {
            assertEquals(DataStoreDspPreferencesRepository.CUSTOM_PRESET_NAME, awaitItem().activePresetName)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
