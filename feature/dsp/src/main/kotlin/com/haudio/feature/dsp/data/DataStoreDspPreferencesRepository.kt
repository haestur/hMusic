package com.haudio.feature.dsp.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.haudio.core.model.DeviceEqProfile
import com.haudio.core.model.DspSettings
import com.haudio.core.model.EqFilterType
import com.haudio.core.model.EqPreset
import com.haudio.core.model.PeqBand
import com.haudio.core.source.api.DspPreferencesRepository
import com.haudio.feature.dsp.di.DspDataStore
import com.haudio.feature.dsp.di.DspIoDispatcher
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
internal data class PersistedPreset(
    val name: String,
    val gainsDb: List<Float>,
)

@Serializable
internal data class PersistedPeqBand(
    val frequencyHz: Float,
    val gainDb: Float,
    val qFactor: Float,
    val filterType: EqFilterType,
    val enabled: Boolean,
)

@Serializable
internal data class PersistedDeviceProfile(
    val deviceKey: String,
    val deviceLabel: String,
    val eqEnabled: Boolean,
    val peqEnabled: Boolean,
    val activePresetName: String,
    val bandGainsDb: List<Float>,
    val peqBands: List<PersistedPeqBand> = emptyList(),
)

@Singleton
public class DataStoreDspPreferencesRepository @Inject constructor(
    @DspDataStore private val dataStore: DataStore<Preferences>,
    @DspIoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : DspPreferencesRepository {

    override val dspSettings: Flow<DspSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> prefs.toDspSettings() }
        .distinctUntilChanged()
        .flowOn(ioDispatcher)

    override val customPresets: Flow<List<EqPreset>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> decodePresets(prefs[KEY_CUSTOM_PRESETS]) }
        .distinctUntilChanged()
        .flowOn(ioDispatcher)

    override suspend fun updateSettings(transform: (DspSettings) -> DspSettings): Unit =
        withContext(ioDispatcher) {
            dataStore.edit { prefs ->
                val current = prefs.toDspSettings()
                val updated = normalizeSettings(transform(current))
                prefs[KEY_EQ_ENABLED] = updated.eqEnabled
                prefs[KEY_PREAMP_DB] = updated.preampDb
                prefs[KEY_LIMITER_ENABLED] = updated.limiterEnabled
                prefs[KEY_BALANCE] = updated.balance
                prefs[KEY_BAND_GAINS_JSON] = json.encodeToString(updated.bandGainsDb.toList())
                prefs[KEY_ACTIVE_PRESET] = updated.activePresetName
                prefs[KEY_PEQ_ENABLED] = updated.peqEnabled
                prefs[KEY_PEQ_BANDS_JSON] = json.encodeToString(
                    updated.peqBands.map { it.toPersisted() },
                )
                prefs[KEY_CROSSFEED_ENABLED] = updated.crossfeedEnabled
                prefs[KEY_CROSSFEED_LEVEL] = updated.crossfeedLevel
                prefs[KEY_PLAYBACK_SPEED] = updated.playbackSpeed
                prefs[KEY_PITCH_SEMITONES] = updated.pitchSemitones
                prefs[KEY_DEVICE_PROFILES_JSON] = json.encodeToString(
                    updated.deviceProfiles.map { profile ->
                        PersistedDeviceProfile(
                            deviceKey = profile.deviceKey,
                            deviceLabel = profile.deviceLabel,
                            eqEnabled = profile.eqEnabled,
                            peqEnabled = profile.peqEnabled,
                            activePresetName = profile.activePresetName,
                            bandGainsDb = profile.bandGainsDb.toList(),
                            peqBands = profile.peqBands.map { it.toPersisted() },
                        )
                    },
                )
            }
        }

    override suspend fun saveCustomPreset(preset: EqPreset): Unit = withContext(ioDispatcher) {
        val trimmedName = preset.name.trim()
        if (trimmedName.isEmpty()) return@withContext
        val normalizedGains = normalizeBandGains(preset.gainsDb).toList()

        dataStore.edit { prefs ->
            val existing = decodePresets(prefs[KEY_CUSTOM_PRESETS])
                .filterNot { it.name.equals(trimmedName, ignoreCase = true) }
            val updated = existing + EqPreset(
                name = trimmedName,
                gainsDb = normalizedGains.toImmutableList(),
                isBuiltIn = false,
            )
            val dtoList = updated.map { PersistedPreset(it.name, it.gainsDb.toList()) }
            prefs[KEY_CUSTOM_PRESETS] = json.encodeToString(dtoList)
        }
    }

    override suspend fun deleteCustomPreset(name: String): Unit = withContext(ioDispatcher) {
        dataStore.edit { prefs ->
            val updated = decodePresets(prefs[KEY_CUSTOM_PRESETS])
                .filterNot { it.name.equals(name, ignoreCase = true) }
            val dtoList = updated.map { PersistedPreset(it.name, it.gainsDb.toList()) }
            prefs[KEY_CUSTOM_PRESETS] = json.encodeToString(dtoList)

            if (prefs[KEY_ACTIVE_PRESET]?.equals(name, ignoreCase = true) == true) {
                prefs[KEY_ACTIVE_PRESET] = CUSTOM_PRESET_NAME
            }
        }
    }

    private fun PeqBand.toPersisted(): PersistedPeqBand = PersistedPeqBand(
        frequencyHz = frequencyHz,
        gainDb = gainDb,
        qFactor = qFactor,
        filterType = filterType,
        enabled = enabled,
    )

    internal companion object {
        const val CUSTOM_PRESET_NAME = "Custom"

        private val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        val KEY_EQ_ENABLED = booleanPreferencesKey("dsp_eq_enabled")
        val KEY_PREAMP_DB = floatPreferencesKey("dsp_preamp_db")
        val KEY_LIMITER_ENABLED = booleanPreferencesKey("dsp_limiter_enabled")
        val KEY_BALANCE = floatPreferencesKey("dsp_balance")
        val KEY_BAND_GAINS_JSON = stringPreferencesKey("dsp_band_gains_json")
        val KEY_ACTIVE_PRESET = stringPreferencesKey("dsp_active_preset")
        val KEY_CUSTOM_PRESETS = stringPreferencesKey("dsp_custom_presets")
        val KEY_PEQ_ENABLED = booleanPreferencesKey("dsp_peq_enabled")
        val KEY_PEQ_BANDS_JSON = stringPreferencesKey("dsp_peq_bands_json")
        val KEY_CROSSFEED_ENABLED = booleanPreferencesKey("dsp_crossfeed_enabled")
        val KEY_CROSSFEED_LEVEL = floatPreferencesKey("dsp_crossfeed_level")
        val KEY_PLAYBACK_SPEED = floatPreferencesKey("dsp_playback_speed")
        val KEY_PITCH_SEMITONES = floatPreferencesKey("dsp_pitch_semitones")
        val KEY_DEVICE_PROFILES_JSON = stringPreferencesKey("dsp_device_profiles_json")

        fun normalizeSettings(settings: DspSettings): DspSettings = DspSettings(
            eqEnabled = settings.eqEnabled,
            preampDb = settings.preampDb.coerceIn(DspSettings.MIN_GAIN_DB, DspSettings.MAX_GAIN_DB),
            limiterEnabled = settings.limiterEnabled,
            balance = settings.balance.coerceIn(-1f, 1f),
            bandGainsDb = normalizeBandGains(settings.bandGainsDb),
            activePresetName = settings.activePresetName.ifBlank { CUSTOM_PRESET_NAME },
            peqEnabled = settings.peqEnabled,
            peqBands = settings.peqBands
                .take(DspSettings.MAX_PEQ_BANDS)
                .map { band ->
                    band.copy(
                        frequencyHz = band.frequencyHz.coerceIn(DspSettings.MIN_PEQ_FREQ_HZ, DspSettings.MAX_PEQ_FREQ_HZ),
                        gainDb = band.gainDb.coerceIn(DspSettings.MIN_GAIN_DB, DspSettings.MAX_GAIN_DB),
                        qFactor = band.qFactor.coerceIn(DspSettings.MIN_Q_FACTOR, DspSettings.MAX_Q_FACTOR),
                    )
                }.toImmutableList(),
            crossfeedEnabled = settings.crossfeedEnabled,
            crossfeedLevel = settings.crossfeedLevel.coerceIn(0f, 1f),
            playbackSpeed = settings.playbackSpeed.coerceIn(DspSettings.MIN_SPEED, DspSettings.MAX_SPEED),
            pitchSemitones = settings.pitchSemitones.coerceIn(DspSettings.MIN_PITCH_SEMITONES, DspSettings.MAX_PITCH_SEMITONES),
            replayGainDb = settings.replayGainDb.coerceIn(-24f, 24f),
            deviceProfiles = settings.deviceProfiles,
        )

        fun normalizeBandGains(raw: List<Float>): ImmutableList<Float> =
            List(DspSettings.BAND_COUNT) { index ->
                (raw.getOrNull(index) ?: 0f)
                    .takeIf { it.isFinite() }
                    ?.coerceIn(DspSettings.MIN_GAIN_DB, DspSettings.MAX_GAIN_DB)
                    ?: 0f
            }.toImmutableList()

        fun Preferences.toDspSettings(): DspSettings {
            val decodedGains = this[KEY_BAND_GAINS_JSON]?.let { encoded ->
                runCatching { json.decodeFromString<List<Float>>(encoded) }.getOrNull()
            } ?: emptyList()

            val decodedPeq = this[KEY_PEQ_BANDS_JSON]?.let { encoded ->
                runCatching { json.decodeFromString<List<PersistedPeqBand>>(encoded) }.getOrNull()
            }?.map {
                PeqBand(
                    frequencyHz = it.frequencyHz,
                    gainDb = it.gainDb,
                    qFactor = it.qFactor,
                    filterType = it.filterType,
                    enabled = it.enabled,
                )
            }?.toImmutableList() ?: persistentListOf()

            val decodedProfiles = this[KEY_DEVICE_PROFILES_JSON]?.let { encoded ->
                runCatching { json.decodeFromString<List<PersistedDeviceProfile>>(encoded) }.getOrNull()
            }?.map { profile ->
                DeviceEqProfile(
                    deviceKey = profile.deviceKey,
                    deviceLabel = profile.deviceLabel,
                    eqEnabled = profile.eqEnabled,
                    peqEnabled = profile.peqEnabled,
                    activePresetName = profile.activePresetName,
                    bandGainsDb = normalizeBandGains(profile.bandGainsDb),
                    peqBands = profile.peqBands.map {
                        PeqBand(
                            frequencyHz = it.frequencyHz,
                            gainDb = it.gainDb,
                            qFactor = it.qFactor,
                            filterType = it.filterType,
                            enabled = it.enabled,
                        )
                    }.toImmutableList(),
                )
            }?.toImmutableList() ?: persistentListOf()

            return normalizeSettings(
                DspSettings(
                    eqEnabled = this[KEY_EQ_ENABLED] ?: false,
                    preampDb = this[KEY_PREAMP_DB] ?: 0f,
                    limiterEnabled = this[KEY_LIMITER_ENABLED] ?: true,
                    balance = this[KEY_BALANCE] ?: 0f,
                    bandGainsDb = normalizeBandGains(decodedGains),
                    activePresetName = this[KEY_ACTIVE_PRESET] ?: DspSettings.FLAT_PRESET_NAME,
                    peqEnabled = this[KEY_PEQ_ENABLED] ?: false,
                    peqBands = decodedPeq,
                    crossfeedEnabled = this[KEY_CROSSFEED_ENABLED] ?: false,
                    crossfeedLevel = this[KEY_CROSSFEED_LEVEL] ?: 0.5f,
                    playbackSpeed = this[KEY_PLAYBACK_SPEED] ?: 1.0f,
                    pitchSemitones = this[KEY_PITCH_SEMITONES] ?: 0f,
                    deviceProfiles = decodedProfiles,
                ),
            )
        }

        private fun decodePresets(rawJson: String?): List<EqPreset> {
            if (rawJson.isNullOrBlank()) return emptyList()
            val dtos = runCatching {
                json.decodeFromString<List<PersistedPreset>>(rawJson)
            }.getOrDefault(emptyList())

            return dtos.map { dto ->
                EqPreset(
                    name = dto.name,
                    gainsDb = normalizeBandGains(dto.gainsDb),
                    isBuiltIn = false,
                )
            }
        }
    }
}
