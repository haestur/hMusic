package com.haudio.core.network

import androidx.compose.runtime.Immutable

public enum class NetworkSourceType {
    SMB,
    WEBDAV,
}

@Immutable
public data class NetworkSourceConfig(
    public val id: Long = 0L,
    public val name: String,
    public val type: NetworkSourceType,
    public val host: String,
    public val port: Int,
    public val shareOrBasePath: String,
    public val username: String,
    public val useHttps: Boolean = false,
)

@Immutable
public data class RemoteFileEntry(
    public val name: String,
    public val remoteUri: String,
    public val relativePath: String,
    public val isDirectory: Boolean,
    public val sizeBytes: Long = 0L,
)

@Immutable
public data class RadioStation(
    public val id: Long = 0L,
    public val name: String,
    public val streamUrl: String,
    public val genre: String = "",
    public val bitrateKbps: Int = 0,
    public val artworkUrl: String = "",
)

@Immutable
public data class IcyMetadata(
    public val streamTitle: String,
    public val artist: String,
    public val title: String,
    public val stationName: String = "",
    public val bitrateKbps: Int = 0,
)

public object NetworkAudioExtensions {
    private val supported = setOf(
        "flac",
        "wav",
        "mp3",
        "m4a",
        "aac",
        "ogg",
        "opus",
        "aiff",
        "aif",
        "ape",
        "wv",
        "dsf",
        "dff",
        "wma",
        "mka",
    )

    public fun isAudioFileName(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        return ext in supported
    }

    public fun extensionOrDefault(fileName: String): String =
        fileName.substringAfterLast('.', missingDelimiterValue = "audio")
            .lowercase()
            .filter(Char::isLetterOrDigit)
            .ifBlank { "audio" }
}
