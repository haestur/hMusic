package com.haudio.feature.library.scanner

import java.io.InputStream
import java.util.Locale

internal data class AudioHeaderInfo(
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val channels: Int = 0,
)

internal object AudioFormatMetadataParser {

    private val supportedExtensions = setOf(
        "flac",
        "wav",
        "mp3",
        "m4a",
        "aac",
        "alac",
        "ogg",
        "oga",
        "opus",
        "wv",
        "ape",
        "aiff",
        "aif",
        "dsf",
        "dff",
        "mka",
        "wma",
    )

    fun isSupportedAudioFile(
        fileName: String,
        mimeType: String?,
    ): Boolean {
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (extension in supportedExtensions) return true
        return mimeType?.startsWith("audio/") == true
    }

    fun normalizeFormat(
        fileNameOrPath: String,
        mimeType: String?,
    ): String {
        val ext = fileNameOrPath.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "flac" -> "FLAC"
            "wav" -> "WAV"
            "mp3" -> "MP3"
            "m4a", "mp4" -> if (mimeType?.contains("alac", ignoreCase = true) == true) "ALAC" else "M4A"
            "alac" -> "ALAC"
            "aac" -> "AAC"
            "ogg", "oga" -> "OGG"
            "opus" -> "OPUS"
            "wv" -> "WV"
            "ape" -> "APE"
            "aiff", "aif" -> "AIFF"
            "dsf", "dff" -> "DSD"
            else -> mimeType
                ?.substringAfter('/')
                ?.substringBefore(';')
                ?.uppercase(Locale.ROOT)
                ?: "AUDIO"
        }
    }

    fun parseTrackNumber(rawTrack: String?): Int {
        if (rawTrack.isNullOrBlank()) return 0
        val beforeSlash = rawTrack.substringBefore('/').trim()
        val parsed = beforeSlash.toIntOrNull() ?: return 0
        // MediaStore encodes disc*1000 + track in some legacy taggers (e.g. 1003 -> track 3).
        return if (parsed >= 1000) parsed % 1000 else parsed
    }

    fun parseDiscNumber(
        rawDisc: String?,
        rawMediaStoreTrack: Int = 0,
    ): Int {
        val parsed = rawDisc?.substringBefore('/')?.trim()?.toIntOrNull()
        if (parsed != null && parsed > 0) return parsed
        return if (rawMediaStoreTrack >= 1000) rawMediaStoreTrack / 1000 else 0
    }

    fun parseHeaderInfo(
        inputStream: InputStream,
        format: String,
    ): AudioHeaderInfo = when (format.uppercase(Locale.ROOT)) {
        "FLAC" -> parseFlacStreamInfo(inputStream)
        "WAV" -> parseWavHeader(inputStream)
        else -> AudioHeaderInfo()
    }

    private fun parseFlacStreamInfo(inputStream: InputStream): AudioHeaderInfo {
        val buffer = ByteArray(42)
        val read = readFully(inputStream, buffer)
        if (read < 26) return AudioHeaderInfo()

        // Signature "fLaC" + metadata block header (type 0 == STREAMINFO)
        if (buffer[0] != 'f'.code.toByte() ||
            buffer[1] != 'L'.code.toByte() ||
            buffer[2] != 'a'.code.toByte() ||
            buffer[3] != 'C'.code.toByte()
        ) {
            return AudioHeaderInfo()
        }

        val blockType = buffer[4].toInt() and 0x7F
        if (blockType != 0) return AudioHeaderInfo()

        // STREAMINFO starts at offset 8; bytes 18..20 hold sampleRate (20 bits), channels (3 bits), bps-1 (5 bits).
        val b18 = buffer[18].toInt() and 0xFF
        val b19 = buffer[19].toInt() and 0xFF
        val b20 = buffer[20].toInt() and 0xFF
        val b21 = buffer[21].toInt() and 0xFF

        val sampleRate = (b18 shl 12) or (b19 shl 4) or (b20 ushr 4)
        val channels = ((b20 ushr 1) and 0x07) + 1
        val bitsPerSample = (((b20 and 0x01) shl 4) or (b21 ushr 4)) + 1

        return AudioHeaderInfo(
            sampleRateHz = sampleRate,
            bitDepth = bitsPerSample,
            channels = channels,
        )
    }

    private fun parseWavHeader(inputStream: InputStream): AudioHeaderInfo {
        val buffer = ByteArray(44)
        val read = readFully(inputStream, buffer)
        if (read < 36) return AudioHeaderInfo()

        if (buffer[0] != 'R'.code.toByte() ||
            buffer[1] != 'I'.code.toByte() ||
            buffer[2] != 'F'.code.toByte() ||
            buffer[3] != 'F'.code.toByte()
        ) {
            return AudioHeaderInfo()
        }
        if (buffer[8] != 'W'.code.toByte() ||
            buffer[9] != 'A'.code.toByte() ||
            buffer[10] != 'V'.code.toByte() ||
            buffer[11] != 'E'.code.toByte()
        ) {
            return AudioHeaderInfo()
        }

        // Standard PCM fmt chunk at offset 12 ("fmt ")
        if (buffer[12] != 'f'.code.toByte() ||
            buffer[13] != 'm'.code.toByte() ||
            buffer[14] != 't'.code.toByte() ||
            buffer[15] != ' '.code.toByte()
        ) {
            return AudioHeaderInfo()
        }

        val channels = (buffer[22].toInt() and 0xFF) or ((buffer[23].toInt() and 0xFF) shl 8)
        val sampleRate = (buffer[24].toInt() and 0xFF) or
            ((buffer[25].toInt() and 0xFF) shl 8) or
            ((buffer[26].toInt() and 0xFF) shl 16) or
            ((buffer[27].toInt() and 0xFF) shl 24)
        val bitDepth = (buffer[34].toInt() and 0xFF) or ((buffer[35].toInt() and 0xFF) shl 8)

        return AudioHeaderInfo(
            sampleRateHz = sampleRate,
            bitDepth = bitDepth,
            channels = channels,
        )
    }

    private fun readFully(
        inputStream: InputStream,
        destination: ByteArray,
    ): Int {
        var offset = 0
        while (offset < destination.size) {
            val count = inputStream.read(destination, offset, destination.size - offset)
            if (count <= 0) break
            offset += count
        }
        return offset
    }
}
