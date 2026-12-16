package com.haudio.core.network

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.haudio.core.database.dao.NetworkSourceDao
import com.haudio.core.database.entity.NetworkSourceEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class RemoteStreamResolver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val networkSourceDao: NetworkSourceDao,
    private val secureCredentialsStore: SecureCredentialsStore,
    private val smbBrowserClient: SmbBrowserClient,
    private val webDavBrowserClient: WebDavBrowserClient,
    private val radioIcyStreamReader: RadioIcyStreamReader,
) {
    private val streamScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    public val icyMetadata: StateFlow<IcyMetadata?> = radioIcyStreamReader.icyMetadata

    public fun isRemoteUri(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase().orEmpty()
        return scheme == SmbBrowserClient.SCHEME_SMB ||
            scheme == WebDavBrowserClient.SCHEME_WEBDAV ||
            scheme == "http" ||
            scheme == "https"
    }

    public fun closeActiveStream() {
        radioIcyStreamReader.stopActiveStream()
    }

    public suspend fun openDescriptor(uri: Uri, fallbackTitle: String = ""): ParcelFileDescriptor? {
        val scheme = uri.scheme?.lowercase().orEmpty()
        return when (scheme) {
            SmbBrowserClient.SCHEME_SMB -> {
                radioIcyStreamReader.stopActiveStream()
                val sourceId = uri.host?.toLongOrNull() ?: return null
                val relPath = uri.getQueryParameter("path").orEmpty()
                val entity = networkSourceDao.getById(sourceId) ?: return null
                val password = secureCredentialsStore.getPassword(sourceId)
                val cached = smbBrowserClient.cacheFile(entity.toConfig(), password, relPath)
                ParcelFileDescriptor.open(cached, ParcelFileDescriptor.MODE_READ_ONLY)
            }

            WebDavBrowserClient.SCHEME_WEBDAV -> {
                radioIcyStreamReader.stopActiveStream()
                val sourceId = uri.host?.toLongOrNull() ?: return null
                val relPath = uri.getQueryParameter("path").orEmpty()
                val entity = networkSourceDao.getById(sourceId) ?: return null
                val password = secureCredentialsStore.getPassword(sourceId)
                val cached = webDavBrowserClient.cacheFile(entity.toConfig(), password, relPath)
                ParcelFileDescriptor.open(cached, ParcelFileDescriptor.MODE_READ_ONLY)
            }

            "http", "https" -> {
                radioIcyStreamReader.openRadioPipe(
                    streamUrl = uri.toString(),
                    stationName = fallbackTitle,
                    scope = streamScope,
                )
            }

            else -> {
                radioIcyStreamReader.stopActiveStream()
                context.contentResolver.openFileDescriptor(uri, "r")
            }
        }
    }

    private fun NetworkSourceEntity.toConfig(): NetworkSourceConfig = NetworkSourceConfig(
        id = id,
        name = name,
        type = if (type.equals("WEBDAV", ignoreCase = true)) {
            NetworkSourceType.WEBDAV
        } else {
            NetworkSourceType.SMB
        },
        host = host,
        port = port,
        shareOrBasePath = shareOrBasePath,
        username = username,
        useHttps = useHttps,
    )
}
