package com.haudio.feature.analyzer

import java.io.InputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

public data class SpectrogramData(
    public val columns: List<FloatArray>,
    public val sampleRateHz: Int,
    public val durationSec: Float,
    public val estimatedCutoffHz: Int,
)

public data class DynamicsMetrics(
    public val dynamicRangeDb: Double,
    public val truePeakDbtp: Double,
)

public object FftAnalyzer {

    private const val FLOOR_DB = -100f

    public fun computePowerSpectrumDb(
        samples: FloatArray,
        offset: Int,
        fftSize: Int,
    ): FloatArray {
        val bins = fftSize / 2
        if (fftSize <= 0 || (fftSize and (fftSize - 1)) != 0) {
            return FloatArray(0)
        }

        val real = DoubleArray(fftSize)
        val imag = DoubleArray(fftSize)
        for (n in 0 until fftSize) {
            val s = if (offset + n < samples.size) samples[offset + n].toDouble() else 0.0
            val hann = 0.5 * (1.0 - cos((2.0 * PI * n) / (fftSize - 1)))
            real[n] = s * hann
        }

        fftInPlace(real, imag)

        val result = FloatArray(bins)
        val norm = fftSize * 0.5
        for (k in 0 until bins) {
            val mag = sqrt(real[k] * real[k] + imag[k] * imag[k]) / norm
            val db = if (mag > 1e-10) (20.0 * log10(mag)).toFloat() else FLOOR_DB
            result[k] = db.coerceIn(FLOOR_DB, 0f)
        }
        return result
    }

    public fun computeSpectrogram(
        samples: FloatArray,
        sampleRateHz: Int,
        fftSize: Int = 1024,
        maxColumns: Int = 96,
    ): SpectrogramData {
        if (samples.isEmpty() || sampleRateHz <= 0) {
            return SpectrogramData(
                columns = emptyList(),
                sampleRateHz = sampleRateHz,
                durationSec = 0f,
                estimatedCutoffHz = 0,
            )
        }

        val hop = max(fftSize / 2, (samples.size - fftSize).coerceAtLeast(1) / maxColumns.coerceAtLeast(1))
        val cols = mutableListOf<FloatArray>()
        var offset = 0
        while (offset + fftSize <= samples.size && cols.size < maxColumns) {
            cols += computePowerSpectrumDb(samples, offset, fftSize)
            offset += hop
        }
        if (cols.isEmpty() && samples.isNotEmpty()) {
            cols += computePowerSpectrumDb(samples, 0, fftSize)
        }

        val bins = fftSize / 2
        var highestActiveBin = 0
        if (cols.isNotEmpty()) {
            for (b in bins - 1 downTo 1) {
                val avgDb = cols.sumOf { it[b].toDouble() } / cols.size
                if (avgDb > -78.0) {
                    highestActiveBin = b
                    break
                }
            }
        }
        val estimatedCutoff = ((highestActiveBin.toDouble() / bins) * (sampleRateHz / 2.0)).toInt()

        return SpectrogramData(
            columns = cols,
            sampleRateHz = sampleRateHz,
            durationSec = samples.size.toFloat() / sampleRateHz.toFloat(),
            estimatedCutoffHz = estimatedCutoff,
        )
    }

    public fun calculateDynamics(
        samples: FloatArray,
        sampleRateHz: Int,
    ): DynamicsMetrics {
        if (samples.isEmpty() || sampleRateHz <= 0) {
            return DynamicsMetrics(dynamicRangeDb = 0.0, truePeakDbtp = -96.0)
        }

        // 4x oversampled linear/Catmull-Rom peak approximation for True Peak (dBTP)
        var peakAbs = 0.0
        for (i in samples.indices) {
            val s0 = samples.getOrElse(i - 1) { 0f }.toDouble()
            val s1 = samples[i].toDouble()
            val s2 = samples.getOrElse(i + 1) { 0f }.toDouble()
            val s3 = samples.getOrElse(i + 2) { 0f }.toDouble()
            peakAbs = max(peakAbs, abs(s1))
            for (step in 1..3) {
                val t = step * 0.25
                val interp = 0.5 * (
                    (2.0 * s1) +
                        (-s0 + s2) * t +
                        (2.0 * s0 - 5.0 * s1 + 4.0 * s2 - s3) * t * t +
                        (-s0 + 3.0 * s1 - 3.0 * s2 + s3) * t * t * t
                    )
                peakAbs = max(peakAbs, abs(interp))
            }
        }

        val truePeakDbtp = if (peakAbs > 1e-10) 20.0 * log10(peakAbs) else -96.0

        // Short-block RMS distribution (top 20% RMS vs peak for DR score)
        val blockFrames = max(256, sampleRateHz / 5) // 200ms blocks
        val rmsList = mutableListOf<Double>()
        var idx = 0
        while (idx < samples.size) {
            val end = minOf(samples.size, idx + blockFrames)
            var sumSq = 0.0
            for (j in idx until end) {
                val s = samples[j].toDouble()
                sumSq += s * s
            }
            val rms = sqrt(sumSq / (end - idx).coerceAtLeast(1))
            if (rms > 1e-8) rmsList += rms
            idx = end
        }

        if (rmsList.isEmpty() || peakAbs <= 1e-10) {
            return DynamicsMetrics(dynamicRangeDb = 0.0, truePeakDbtp = truePeakDbtp)
        }

        rmsList.sortDescending()
        val topCount = max(1, rmsList.size / 5)
        var topEnergy = 0.0
        for (i in 0 until topCount) {
            topEnergy += rmsList[i] * rmsList[i]
        }
        val topRms = sqrt(topEnergy / topCount)
        val drDb = (20.0 * log10(peakAbs / max(topRms, 1e-9))).coerceIn(0.0, 40.0)

        return DynamicsMetrics(
            dynamicRangeDb = drDb,
            truePeakDbtp = truePeakDbtp,
        )
    }

    public fun extractFlacMd5Hex(inputStream: InputStream): String? {
        val header = ByteArray(42)
        var offset = 0
        while (offset < header.size) {
            val count = inputStream.read(header, offset, header.size - offset)
            if (count <= 0) break
            offset += count
        }
        if (offset < 42) return null
        if (header[0] != 'f'.code.toByte() ||
            header[1] != 'L'.code.toByte() ||
            header[2] != 'a'.code.toByte() ||
            header[3] != 'C'.code.toByte()
        ) {
            return null
        }
        val blockType = header[4].toInt() and 0x7F
        if (blockType != 0) return null

        val md5Bytes = header.copyOfRange(26, 42)
        if (md5Bytes.all { it == 0.toByte() }) return "Не записан"
        return md5Bytes.joinToString(separator = "") { b -> "%02X".format(b.toInt() and 0xFF) }
    }

    private fun fftInPlace(real: DoubleArray, imag: DoubleArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]
                val ti = imag[i]
                real[i] = real[j]
                imag[i] = imag[j]
                real[j] = tr
                imag[j] = ti
            }
        }

        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wLenReal = cos(ang)
            val wLenImag = sin(ang)
            var i = 0
            while (i < n) {
                var wReal = 1.0
                var wImag = 0.0
                for (k in 0 until len / 2) {
                    val uReal = real[i + k]
                    val uImag = imag[i + k]
                    val idx2 = i + k + len / 2
                    val vReal = real[idx2] * wReal - imag[idx2] * wImag
                    val vImag = real[idx2] * wImag + imag[idx2] * wReal
                    real[i + k] = uReal + vReal
                    imag[i + k] = uImag + vImag
                    real[idx2] = uReal - vReal
                    imag[idx2] = uImag - vImag
                    val nextWReal = wReal * wLenReal - wImag * wLenImag
                    wImag = wReal * wLenImag + wImag * wLenReal
                    wReal = nextWReal
                }
                i += len
            }
            len = len shl 1
        }
    }
}
