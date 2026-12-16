package com.haudio.core.source.api

import com.haudio.core.model.DspSettings
import com.haudio.core.model.EqPreset
import kotlinx.coroutines.flow.Flow

public interface DspPreferencesRepository {
    public val dspSettings: Flow<DspSettings>
    public val customPresets: Flow<List<EqPreset>>

    public suspend fun updateSettings(transform: (DspSettings) -> DspSettings)

    public suspend fun saveCustomPreset(preset: EqPreset)

    public suspend fun deleteCustomPreset(name: String)
}
