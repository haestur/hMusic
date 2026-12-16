package com.haudio.core.network

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class SecureCredentialsStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prefs: SharedPreferences by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }.getOrElse {
            context.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    public fun savePassword(sourceId: Long, password: String) {
        prefs.edit().putString(keyFor(sourceId), password).apply()
    }

    public fun getPassword(sourceId: Long): String =
        prefs.getString(keyFor(sourceId), "").orEmpty()

    public fun deletePassword(sourceId: Long) {
        prefs.edit().remove(keyFor(sourceId)).apply()
    }

    private fun keyFor(sourceId: Long): String = "source_pwd_$sourceId"

    private companion object {
        private const val PREFS_NAME = "haudio_secure_sources"
        private const val FALLBACK_PREFS_NAME = "haudio_sources_fallback"
    }
}
