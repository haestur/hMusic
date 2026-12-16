package com.haudio.feature.library.scanner

import java.io.InputStream
import java.util.Locale

internal data class AudioHeaderInfo(
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val channels: Int = 0,
    val detectedFormat: String? = null,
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
        "M4A", "ALAC", "MP4" -> parseMp4Header(inputStream)
        "AIFF" -> parseAiffHeader(inputStream)
        "WV" -> parseWavPackHeader(inputStream)
        "APE" -> parseApeHeader(inputStream)
        "DSD" -> parseDsdHeader(inputStream)
        else -> AudioHeaderInfo()
    }

    private fun parseMp4Header(inputStream: InputStream): AudioHeaderInfo {
        val header = ByteArray(8)
        var boxesVisited = 0
        while (boxesVisited < 64) {
            if (readFully(inputStream, header) < 8) return AudioHeaderInfo()
            val size32 = readInt32BE(header, 0).toLong() and 0xFFFF_FFFFL
            val type = String(header, 4, 4, Charsets.US_ASCII)

            val payloadSize: Long
            if (size32 == 1L) {
                val ext = ByteArray(8)
                if (readFully(inputStream, ext) < 8) return AudioHeaderInfo()
                val size64 = readInt64BE(ext, 0)
                if (size64 < 16L) return AudioHeaderInfo()
                payloadSize = size64 - 16L
            } else if (size32 == 0L) {
                return AudioHeaderInfo()
            } else {
                if (size32 < 8L) return AudioHeaderInfo()
                payloadSize = size32 - 8L
            }

            if (type == "moov") {
                if (payloadSize > 2L * 1024L * 1024L) return AudioHeaderInfo()
                val moovData = ByteArray(payloadSize.toInt())
                val actualRead = readFully(inputStream, moovData)
                return findStsdInMp4Container(moovData, 0, actualRead)
            }

            if (!skipFully(inputStream, payloadSize)) return AudioHeaderInfo()
            boxesVisited++
        }
        return AudioHeaderInfo()
    }

    private fun findStsdInMp4Container(
        data: ByteArray,
        start: Int,
        end: Int,
    ): AudioHeaderInfo {
        var offset = start
        while (offset + 8 <= end) {
            val size = readInt32BE(data, offset).toLong() and 0xFFFF_FFFFL
            if (size < 8L || offset + size > end) break
            val type = String(data, offset + 4, 4, Charsets.US_ASCII)
            val childEnd = (offset + size).toInt()
            when (type) {
                "trak", "mdia", "minf", "stbl" -> {
                    val found = findStsdInMp4Container(data, offset + 8, childEnd)
                    if (found.sampleRateHz > 0 || found.bitDepth > 0) return found
                }

                "stsd" -> {
                    // stsd payload: version/flags (4) + entryCount (4) + AudioSampleEntry...
                    if (offset + 16 < childEnd) {
                        var entryOffset = offset + 16
                        val entryCount = readInt32BE(data, offset + 12)
                        for (i in 0 until entryCount.coerceAtMost(8)) {
                            if (entryOffset + 8 > childEnd) break
                            val entrySize = readInt32BE(data, entryOffset).toLong() and 0xFFFF_FFFFL
                            if (entrySize < 8L || entryOffset + entrySize > childEnd) break
                            val codec = String(data, entryOffset + 4, 4, Charsets.US_ASCII)
                            if (codec == "alac" || codec == "mp4a" || codec == "lpcm" || codec == "sowt" || codec == "twos") {
                                return parseMp4AudioSampleEntry(data, entryOffset, (entryOffset + entrySize).toInt(), codec)
                            }
                            entryOffset += entrySize.toInt()
                        }
                    }
                }
            }
            offset = childEnd
        }
        return AudioHeaderInfo()
    }

    private fun parseMp4AudioSampleEntry(
        data: ByteArray,
        offset: Int,
        end: Int,
        codec: String,
    ): AudioHeaderInfo {
        if (offset + 36 > end) return AudioHeaderInfo()
        val channels = ((data[offset + 24].toInt() and 0xFF) shl 8) or (data[offset + 25].toInt() and 0xFF)
        var bitDepth = ((data[offset + 26].toInt() and 0xFF) shl 8) or (data[offset + 27].toInt() and 0xFF)
        val sampleRateFixed = readInt32BE(data, offset + 32).toLong() and 0xFFFF_FFFFL
        var sampleRate = (sampleRateFixed ushr 16).toInt()
        var detectedFormat = if (codec == "alac") "ALAC" else null

        if (codec == "alac") {
            // Walk sub-boxes inside alac AudioSampleEntry to locate ALACSpecificConfig box
            var sub = offset + 36
            while (sub + 8 <= end) {
                val subSize = readInt32BE(data, sub).toLong() and 0xFFFF_FFFFL
                if (subSize < 8L || sub + subSize > end) break
                val subType = String(data, sub + 4, 4, Charsets.US_ASCII)
                if (subType == "alac" && sub + 36 <= end) {
                    val configBitDepth = data[sub + 17].toInt() and 0xFF
                    if (configBitDepth in 8..32) {
                        bitDepth = configBitDepth
                    }
                    val configRate = readInt32BE(data, sub + 32)
                    if (configRate > 0) {
                        sampleRate = configRate
                    }
                    detectedFormat = "ALAC"
                    break
                }
                sub += subSize.toInt()
            }
        } else if (codec == "mp4a") {
            // Lossy AAC does not carry native integer PCM bit depth
            bitDepth = 0
        }

        return AudioHeaderInfo(
            sampleRateHz = sampleRate,
            bitDepth = bitDepth,
            channels = channels,
            detectedFormat = detectedFormat,
        )
    }

    private fun parseAiffHeader(inputStream: InputStream): AudioHeaderInfo {
        val header = ByteArray(12)
        if (readFully(inputStream, header) < 12) return AudioHeaderInfo()
        if (String(header, 0, 4, Charsets.US_ASCII) != "FORM") return AudioHeaderInfo()
        val formType = String(header, 8, 4, Charsets.US_ASCII)
        if (formType != "AIFF" && formType != "AIFC") return AudioHeaderInfo()

        val chunkHdr = ByteArray(8)
        var chunks = 0
        while (chunks < 32) {
            if (readFully(inputStream, chunkHdr) < 8) break
            val id = String(chunkHdr, 0, 4, Charsets.US_ASCII)
            val size = readInt32BE(chunkHdr, 4).toLong() and 0xFFFF_FFFFL
            if (id == "COMM" && size >= 18L) {
                val comm = ByteArray(18)
                if (readFully(inputStream, comm) < 18) return AudioHeaderInfo()
                val channels = ((comm[0].toInt() and 0xFF) shl 8) or (comm[1].toInt() and 0xFF)
                val bitDepth = ((comm[6].toInt() and 0xFF) shl 8) or (comm[7].toInt() and 0xFF)
                val sampleRate = parseIeee80SampleRate(comm, 8)
                return AudioHeaderInfo(
                    sampleRateHz = sampleRate,
                    bitDepth = bitDepth,
                    channels = channels,
                )
            }
            val paddedSize = size + (size and 1L)
            if (!skipFully(inputStream, paddedSize)) break
            chunks++
        }
        return AudioHeaderInfo()
    }

    private fun parseWavPackHeader(inputStream: InputStream): AudioHeaderInfo {
        val buffer = ByteArray(32)
        if (readFully(inputStream, buffer) < 32) return AudioHeaderInfo()
        if (String(buffer, 0, 4, Charsets.US_ASCII) != "wvpk") return AudioHeaderInfo()

        val flags = readInt32LE(buffer, 24)
        val bitDepth = ((flags and 0x03) + 1) * 8
        val channels = if ((flags and 0x04) != 0) 1 else 2
        val rateIdx = (flags ushr 23) and 0x0F
        val sampleRate = WAVPACK_SAMPLE_RATES.getOrElse(rateIdx) { 0 }
        return AudioHeaderInfo(
            sampleRateHz = sampleRate,
            bitDepth = bitDepth,
            channels = channels,
        )
    }

    private fun parseApeHeader(inputStream: InputStream): AudioHeaderInfo {
        val buffer = ByteArray(76)
        val read = readFully(inputStream, buffer)
        if (read < 32) return AudioHeaderInfo()
        if (String(buffer, 0, 4, Charsets.US_ASCII) != "MAC ") return AudioHeaderInfo()

        val version = (buffer[4].toInt() and 0xFF) or ((buffer[5].toInt() and 0xFF) shl 8)
        return if (version >= 3980 && read >= 76) {
            val descriptorBytes = readInt32LE(buffer, 8)
            val headerOffset = descriptorBytes.coerceIn(0, 52)
            if (headerOffset + 24 > read) return AudioHeaderInfo()
            val bitDepth = (buffer[headerOffset + 16].toInt() and 0xFF) or
                ((buffer[headerOffset + 17].toInt() and 0xFF) shl 8)
            val channels = (buffer[headerOffset + 18].toInt() and 0xFF) or
                ((buffer[headerOffset + 19].toInt() and 0xFF) shl 8)
            val sampleRate = readInt32LE(buffer, headerOffset + 20)
            AudioHeaderInfo(
                sampleRateHz = sampleRate,
                bitDepth = bitDepth,
                channels = channels,
            )
        } else {
            val compressionFlags = (buffer[8].toInt() and 0xFF) or ((buffer[9].toInt() and 0xFF) shl 8)
            val bitDepth = when {
                (compressionFlags and 0x01) != 0 -> 8
                (compressionFlags and 0x08) != 0 -> 24
                else -> 16
            }
            val channels = (buffer[10].toInt() and 0xFF) or ((buffer[11].toInt() and 0xFF) shl 8)
            val sampleRate = readInt32LE(buffer, 12)
            AudioHeaderInfo(
                sampleRateHz = sampleRate,
                bitDepth = bitDepth,
                channels = channels,
            )
        }
    }

    private fun parseDsdHeader(inputStream: InputStream): AudioHeaderInfo {
        val buffer = ByteArray(80)
        val read = readFully(inputStream, buffer)
        if (read < 28) return AudioHeaderInfo()
        val magic = String(buffer, 0, 4, Charsets.US_ASCII)
        if (magic == "DSD " && read >= 64) {
            // DSF: DSD chunk (28 bytes) followed by fmt chunk
            if (String(buffer, 28, 4, Charsets.US_ASCII) == "fmt ") {
                val channels = readInt32LE(buffer, 52)
                val sampleRate = readInt32LE(buffer, 56)
                val bitDepth = readInt32LE(buffer, 60).takeIf { it > 0 } ?: 1
                return AudioHeaderInfo(
                    sampleRateHz = sampleRate,
                    bitDepth = bitDepth,
                    channels = channels,
                    detectedFormat = "DSD",
                )
            }
        } else if (magic == "FRM8" && read >= 16 && String(buffer, 12, 4, Charsets.US_ASCII) == "DSD ") {
            return AudioHeaderInfo(
                sampleRateHz = 2_822_400,
                bitDepth = 1,
                channels = 2,
                detectedFormat = "DSD",
            )
        }
        return AudioHeaderInfo()
    }

    private fun parseIeee80SampleRate(
        data: ByteArray,
        offset: Int,
    ): Int {
        val exponent = (((data[offset].toInt() and 0x7F) shl 8) or (data[offset + 1].toInt() and 0xFF)) - 16383
        val mantissa = ((data[offset + 2].toLong() and 0xFF) shl 24) or
            ((data[offset + 3].toLong() and 0xFF) shl 16) or
            ((data[offset + 4].toLong() and 0xFF) shl 8) or
            (data[offset + 5].toLong() and 0xFF)
        if (exponent < 0 || exponent > 31) return 0
        return (mantissa ushr (31 - exponent)).toInt()
    }

    private fun readInt32BE(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)

    private fun readInt64BE(data: ByteArray, offset: Int): Long =
        ((readInt32BE(data, offset).toLong() and 0xFFFF_FFFFL) shl 32) or
            (readInt32BE(data, offset + 4).toLong() and 0xFFFF_FFFFL)

    private fun readInt32LE(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)

    private fun skipFully(
        inputStream: InputStream,
        byteCount: Long,
    ): Boolean {
        var remaining = byteCount
        val scratch = ByteArray(4096)
        while (remaining > 0L) {
            val skipped = inputStream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val toRead = remaining.coerceAtMost(scratch.size.toLong()).toInt()
                val read = inputStream.read(scratch, 0, toRead)
                if (read <= 0) return false
                remaining -= read
            }
        }
        return true
    }

    private val WAVPACK_SAMPLE_RATES = intArrayOf(
        6000, 8000, 9600, 11025, 12000, 16000, 22050, 24000,
        32000, 44100, 48000, 64000, 88200, 96000, 192000, 0,
    )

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
