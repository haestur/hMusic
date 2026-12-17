package com.haudio.playback

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.haudio.core.model.PlaybackSessionSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.playbackSessionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "haudio_playback_session",
)

@Singleton
class DataStorePlaybackSessionRepository internal constructor(
    private val dataStore: DataStore<Preferences>,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context.playbackSessionDataStore)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun saveSnapshot(snapshot: PlaybackSessionSnapshot) {
        val encoded = runCatching { json.encodeToString(snapshot) }.getOrNull() ?: return
        dataStore.edit { prefs ->
            prefs[KEY_SESSION_JSON] = encoded
        }
    }

    suspend fun loadSnapshot(): PlaybackSessionSnapshot? {
        val raw = runCatching { dataStore.data.first()[KEY_SESSION_JSON] }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: return null
        return runCatching { json.decodeFromString<PlaybackSessionSnapshot>(raw) }.getOrNull()
    }

    suspend fun clearSnapshot() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_SESSION_JSON)
        }
    }

    private companion object {
        private val KEY_SESSION_JSON = stringPreferencesKey("last_session_snapshot_json")
    }
}
