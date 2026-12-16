package com.haudio.core.network

import android.content.Context
import android.net.Uri
import com.thegrizzlylabs.sardineandroid.impl.OkHttpSardine
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class WebDavBrowserClient @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    public fun listDirectory(
        source: NetworkSourceConfig,
        password: String,
        relativePath: String,
    ): List<RemoteFileEntry> {
        val sardine = OkHttpSardine().apply {
            if (source.username.isNotBlank()) {
                setCredentials(source.username, password)
            }
        }
        val targetUrl = buildTargetUrl(source, relativePath, trailingSlash = true)
        val targetPathNorm = Uri.parse(targetUrl).path.orEmpty().trimEnd('/')

        return sardine.list(targetUrl)
            .asSequence()
            .filter { res ->
                val resPath = res.path.orEmpty().trimEnd('/')
                resPath != targetPathNorm && res.name.isNotBlank()
            }
            .mapNotNull { res ->
                if (!res.isDirectory && !NetworkAudioExtensions.isAudioFileName(res.name)) {
                    return@mapNotNull null
                }
                val childRel = if (relativePath.isBlank()) {
                    res.name
                } else {
                    "${relativePath.trim('/')}/${res.name}"
                }
                RemoteFileEntry(
                    name = res.name,
                    remoteUri = buildWebDavUri(source.id, childRel),
                    relativePath = childRel,
                    isDirectory = res.isDirectory,
                    sizeBytes = if (res.isDirectory) 0L else (res.contentLength ?: 0L),
                )
            }
            .sortedWith(compareBy<RemoteFileEntry>({ !it.isDirectory }, { it.name.lowercase() }))
            .toList()
    }

    public fun cacheFile(
        source: NetworkSourceConfig,
        password: String,
        relativePath: String,
    ): File {
        val sardine = OkHttpSardine().apply {
            if (source.username.isNotBlank()) {
                setCredentials(source.username, password)
            }
        }
        val targetUrl = buildTargetUrl(source, relativePath, trailingSlash = false)
        val cacheDir = File(context.cacheDir, "network_cache").apply { mkdirs() }
        val ext = NetworkAudioExtensions.extensionOrDefault(relativePath)
        val targetFile = File(cacheDir, "dav_${source.id}_${sha256Short(targetUrl)}.$ext")
        val tempFile = File(cacheDir, "${targetFile.name}.tmp")

        sardine.get(targetUrl).use { input ->
            tempFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 32 * 1024)
            }
        }
        if (targetFile.exists()) targetFile.delete()
        tempFile.renameTo(targetFile)
        return targetFile
    }

    private fun buildTargetUrl(
        source: NetworkSourceConfig,
        relativePath: String,
        trailingSlash: Boolean,
    ): String {
        val scheme = if (source.useHttps) "https" else "http"
        val basePath = source.shareOrBasePath.trim('/')
        val subPath = relativePath.trim('/')
        val segments = (basePath.split('/') + subPath.split('/'))
            .filter { it.isNotBlank() }
        val builder = Uri.Builder()
            .scheme(scheme)
            .encodedAuthority("${source.host}:${source.port}")
        segments.forEach { seg -> builder.appendPath(seg) }
        val raw = builder.build().toString()
        return if (trailingSlash && !raw.endsWith("/")) "$raw/" else raw
    }

    private fun buildWebDavUri(sourceId: Long, relativePath: String): String =
        Uri.Builder()
            .scheme(SCHEME_WEBDAV)
            .authority(sourceId.toString())
            .appendQueryParameter("path", relativePath)
            .build()
            .toString()

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.take(12).joinToString("") { b -> "%02x".format(b) }
    }

    public companion object {
        public const val SCHEME_WEBDAV: String = "haudio-webdav"
    }
}
