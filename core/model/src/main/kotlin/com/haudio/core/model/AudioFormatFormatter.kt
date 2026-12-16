package com.haudio.core.model

import java.util.Locale
import kotlin.math.abs

public object AudioFormatFormatter {

    public fun formatSampleRate(sampleRateHz: Int): String {
        if (sampleRateHz <= 0) return ""
        return when {
            sampleRateHz < 1_000 -> "$sampleRateHz Hz"
            sampleRateHz < 1_000_000 -> {
                val khz = sampleRateHz / 1_000.0
                val roundedTenth = (khz * 10.0).toInt()
                when {
                    sampleRateHz % 1_000 == 0 -> "${sampleRateHz / 1_000} kHz"
                    sampleRateHz % 100 == 0 -> String.format(Locale.US, "%.1f kHz", roundedTenth / 10.0)
                    else -> {
                        val raw = String.format(Locale.US, "%.2f", khz)
                            .trimEnd('0')
                            .trimEnd('.')
                        "$raw kHz"
                    }
                }
            }

            else -> {
                val mhz = sampleRateHz / 1_000_000.0
                val oneDecimal = ((mhz * 10.0).toInt()) / 10.0
                val formatted = if (abs(oneDecimal - oneDecimal.toInt()) < 1e-6) {
                    oneDecimal.toInt().toString()
                } else {
                    String.format(Locale.US, "%.1f", oneDecimal)
                }
                "$formatted MHz"
            }
        }
    }

    public fun formatBitDepth(bitDepth: Int): String =
        if (bitDepth > 0) "$bitDepth-bit" else ""

    public fun formatSampleRateAndBitDepth(
        sampleRateHz: Int,
        bitDepth: Int,
    ): String {
        val bitPart = formatBitDepth(bitDepth)
        val ratePart = formatSampleRate(sampleRateHz)
        return when {
            bitPart.isNotEmpty() && ratePart.isNotEmpty() -> "$bitPart / $ratePart"
            bitPart.isNotEmpty() -> bitPart
            ratePart.isNotEmpty() -> ratePart
            else -> ""
        }
    }

    public fun formatTrackQualityBadge(
        track: AudioTrack,
        includeBitrate: Boolean = false,
    ): String {
        val parts = mutableListOf<String>()
        if (track.format.isNotBlank()) {
            parts += track.format
        }
        val spec = formatSampleRateAndBitDepth(
            sampleRateHz = track.sampleRateHz,
            bitDepth = track.bitDepth,
        )
        if (spec.isNotEmpty()) {
            parts += spec
        }
        if (includeBitrate && track.bitrateKbps > 0) {
            parts += "${track.bitrateKbps} kbps"
        } else if (spec.isEmpty() && track.bitrateKbps > 0) {
            parts += "${track.bitrateKbps} kbps"
        }
        return parts.joinToString(separator = " • ")
    }
}
