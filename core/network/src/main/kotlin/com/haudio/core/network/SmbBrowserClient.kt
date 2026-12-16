package com.haudio.core.network

import android.content.Context
import android.net.Uri
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import java.util.EnumSet
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class SmbBrowserClient @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val smbConfig: SmbConfig = SmbConfig.builder()
        .withTimeout(15, TimeUnit.SECONDS)
        .withSoTimeout(20, TimeUnit.SECONDS)
        .build()

    public fun listDirectory(
        source: NetworkSourceConfig,
        password: String,
        relativePath: String,
    ): List<RemoteFileEntry> {
        val shareName = source.shareOrBasePath.trim('/').substringBefore('/')
        require(shareName.isNotBlank()) { "Укажите имя SMB-ресурса (share)" }

        val normalizedSub = buildNormalizedPath(source.shareOrBasePath, relativePath)
        return SMBClient(smbConfig).use { client ->
            val connection = client.connect(source.host, source.port)
            val auth = buildAuthContext(source.username, password)
            val session = connection.authenticate(auth)
            session.use { s ->
                val diskShare = s.connectShare(shareName) as? DiskShare
                    ?: error("Ресурс $shareName не является файловой шарой SMB")
                diskShare.use { share ->
                    share.list(normalizedSub)
                        .asSequence()
                        .filter { info -> info.fileName != "." && info.fileName != ".." }
                        .mapNotNull { info ->
                            val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                            if (!isDir && !NetworkAudioExtensions.isAudioFileName(info.fileName)) {
                                return@mapNotNull null
                            }
                            val childRel = if (relativePath.isBlank()) {
                                info.fileName
                            } else {
                                "${relativePath.trim('/')}/${info.fileName}"
                            }
                            RemoteFileEntry(
                                name = info.fileName,
                                remoteUri = buildSmbUri(source.id, childRel),
                                relativePath = childRel,
                                isDirectory = isDir,
                                sizeBytes = if (isDir) 0L else info.endOfFile,
                            )
                        }
                        .sortedWith(compareBy<RemoteFileEntry>({ !it.isDirectory }, { it.name.lowercase() }))
                        .toList()
                }
            }
        }
    }

    public fun cacheFile(
        source: NetworkSourceConfig,
        password: String,
        relativePath: String,
    ): File {
        val shareName = source.shareOrBasePath.trim('/').substringBefore('/')
        require(shareName.isNotBlank()) { "Пустое имя SMB-шары" }

        val fullSharePath = buildNormalizedPath(source.shareOrBasePath, relativePath)
        val cacheDir = File(context.cacheDir, "network_cache").apply { mkdirs() }
        val ext = NetworkAudioExtensions.extensionOrDefault(relativePath)
        val targetFile = File(cacheDir, "smb_${source.id}_${sha256Short(fullSharePath)}.$ext")

        SMBClient(smbConfig).use { client ->
            val connection = client.connect(source.host, source.port)
            val auth = buildAuthContext(source.username, password)
            connection.authenticate(auth).use { session ->
                val diskShare = session.connectShare(shareName) as? DiskShare
                    ?: error("Ресурс $shareName недоступен")
                diskShare.use { share ->
                    val smbFile = share.openFile(
                        fullSharePath,
                        EnumSet.of(AccessMask.GENERIC_READ),
                        null,
                        SMB2ShareAccess.ALL,
                        SMB2CreateDisposition.FILE_OPEN,
                        null,
                    )
                    smbFile.use { remoteFile ->
                        val remoteSize = remoteFile.fileInformation.standardInformation.endOfFile
                        if (targetFile.exists() && remoteSize > 0L && targetFile.length() == remoteSize) {
                            return targetFile
                        }
                        val tempFile = File(cacheDir, "${targetFile.name}.tmp")
                        remoteFile.inputStream.use { input ->
                            tempFile.outputStream().use { output ->
                                input.copyTo(output, bufferSize = 32 * 1024)
                            }
                        }
                        if (targetFile.exists()) targetFile.delete()
                        tempFile.renameTo(targetFile)
                    }
                }
            }
        }
        return targetFile
    }

    private fun buildNormalizedPath(shareOrBasePath: String, relativePath: String): String {
        val baseSub = shareOrBasePath.trim('/').substringAfter('/', missingDelimiterValue = "")
        val parts = listOf(baseSub, relativePath.trim('/'))
            .filter { it.isNotBlank() }
        return parts.joinToString("\\")
    }

    private fun buildAuthContext(username: String, password: String): AuthenticationContext =
        if (username.isBlank()) {
            AuthenticationContext.anonymous()
        } else {
            AuthenticationContext(username, password.toCharArray(), null)
        }

    private fun buildSmbUri(sourceId: Long, relativePath: String): String =
        Uri.Builder()
            .scheme(SCHEME_SMB)
            .authority(sourceId.toString())
            .appendQueryParameter("path", relativePath)
            .build()
            .toString()

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.take(12).joinToString("") { b -> "%02x".format(b) }
    }

    public companion object {
        public const val SCHEME_SMB: String = "haudio-smb"
    }
}
