package com.haudio.core.network

import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.EOFException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class RadioIcyStreamReader @Inject constructor() {

    private val _icyMetadata = MutableStateFlow<IcyMetadata?>(null)
    public val icyMetadata: StateFlow<IcyMetadata?> = _icyMetadata.asStateFlow()

    @Volatile
    private var activeJob: Job? = null

    public fun clearMetadata() {
        _icyMetadata.value = null
    }

    public fun stopActiveStream() {
        activeJob?.cancel()
        activeJob = null
        _icyMetadata.value = null
    }

    public fun openRadioPipe(
        streamUrl: String,
        stationName: String = "",
        scope: CoroutineScope,
    ): ParcelFileDescriptor? {
        stopActiveStream()
        val pipe = runCatching { ParcelFileDescriptor.createReliablePipe() }.getOrNull()
            ?: return null
        val readSide = pipe[0]
        val writeSide = pipe[1]

        activeJob = scope.launch(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(writeSide).use { pipeOut ->
                    connection = openFollowRedirects(streamUrl)
                    val conn = connection ?: return@use
                    val metaInt = conn.getHeaderField("icy-metaint")?.trim()?.toIntOrNull() ?: 0
                    val headerStation = conn.getHeaderField("icy-name")?.trim().orEmpty()
                        .ifBlank { stationName }
                    val bitrateKbps = conn.getHeaderField("icy-br")?.trim()?.toIntOrNull() ?: 0

                    if (headerStation.isNotBlank()) {
                        _icyMetadata.value = IcyMetadata(
                            streamTitle = headerStation,
                            artist = headerStation,
                            title = "",
                            stationName = headerStation,
                            bitrateKbps = bitrateKbps,
                        )
                    }

                    conn.inputStream.use { input ->
                        val buffer = ByteArray(16 * 1024)
                        if (metaInt <= 0) {
                            while (isActive) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                pipeOut.write(buffer, 0, read)
                                pipeOut.flush()
                            }
                        } else {
                            var remainingAudio = metaInt
                            while (isActive) {
                                val chunk = minOf(remainingAudio, buffer.size)
                                val read = input.read(buffer, 0, chunk)
                                if (read <= 0) break
                                pipeOut.write(buffer, 0, read)
                                pipeOut.flush()
                                remainingAudio -= read

                                if (remainingAudio == 0) {
                                    val lenByte = input.read()
                                    if (lenByte < 0) break
                                    val metaSize = lenByte * 16
                                    if (metaSize > 0) {
                                        val metaBytes = readExactBytes(input, metaSize)
                                            ?: break
                                        val metaString = metaBytes
                                            .toString(Charsets.UTF_8)
                                            .trim('\u0000', ' ')
                                        parseMetadataString(
                                            raw = metaString,
                                            stationName = headerStation,
                                            bitrateKbps = bitrateKbps,
                                        )?.let { parsed ->
                                            _icyMetadata.value = parsed
                                        }
                                    }
                                    remainingAudio = metaInt
                                }
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
                runCatching { writeSide.close() }
            } finally {
                runCatching { connection?.disconnect() }
            }
        }
        return readSide
    }

    private fun openFollowRedirects(initialUrl: String): HttpURLConnection? {
        var currentUrl = initialUrl
        repeat(5) {
            val conn = (URL(currentUrl).openConnection() as? HttpURLConnection) ?: return null
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("Icy-MetaData", "1")
            conn.setRequestProperty("User-Agent", "hAudio/1.0")
            conn.connect()

            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location").orEmpty()
                conn.disconnect()
                if (location.isBlank()) return null
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        return null
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray? {
        val out = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = try {
                input.read(out, offset, count - offset)
            } catch (_: EOFException) {
                -1
            }
            if (read <= 0) return null
            offset += read
        }
        return out
    }

    public companion object {
        private val STREAM_TITLE_REGEX = Regex("""StreamTitle\s*=\s*'(.*?)';""", RegexOption.IGNORE_CASE)

        public fun parseMetadataString(
            raw: String,
            stationName: String = "",
            bitrateKbps: Int = 0,
        ): IcyMetadata? {
            val match = STREAM_TITLE_REGEX.find(raw)
                ?: Regex("""StreamTitle\s*=\s*'([^']*)'""", RegexOption.IGNORE_CASE).find(raw)
                ?: return null
            val streamTitle = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (streamTitle.isBlank()) return null

            val dashIndex = streamTitle.indexOf(" - ")
            val artist: String
            val title: String
            if (dashIndex > 0) {
                artist = streamTitle.substring(0, dashIndex).trim()
                title = streamTitle.substring(dashIndex + 3).trim()
            } else {
                artist = stationName
                title = streamTitle
            }
            return IcyMetadata(
                streamTitle = streamTitle,
                artist = artist,
                title = title,
                stationName = stationName,
                bitrateKbps = bitrateKbps,
            )
        }
    }
}
