package com.haudio.core.audioengine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import androidx.annotation.RequiresApi
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

public data class BitPerfectResolution(
    public val isBitPerfectActive: Boolean,
    public val targetDeviceId: Int,
    public val fallbackDescription: String,
)

@Singleton
public class BitPerfectAudioHelper @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    public fun tryConfigureBitPerfect(
        sampleRateHz: Int,
        bitDepth: Int,
    ): BitPerfectResolution {
        val outputDevices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val usbDevice = outputDevices.firstOrNull { device ->
            device.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                device.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
        val targetDevice = usbDevice ?: outputDevices.firstOrNull { device ->
            device.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
        } ?: return BitPerfectResolution(
            isBitPerfectActive = false,
            targetDeviceId = 0,
            fallbackDescription = "System (внешний ЦАП не обнаружен)",
        )

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return BitPerfectResolution(
                isBitPerfectActive = false,
                targetDeviceId = targetDevice.id,
                fallbackDescription = "Oboe Exclusive (Android < 14)",
            )
        }

        return configureApi34BitPerfect(
            device = targetDevice,
            sampleRateHz = sampleRateHz,
            bitDepth = bitDepth,
        )
    }

    public fun clearPreferredAttributes() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            clearApi34Attributes()
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun configureApi34BitPerfect(
        device: AudioDeviceInfo,
        sampleRateHz: Int,
        bitDepth: Int,
    ): BitPerfectResolution {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val supported = runCatching { audioManager.getSupportedMixerAttributes(device) }
            .getOrDefault(emptyList())

        val preferredEncoding = when (bitDepth) {
            32 -> AudioFormat.ENCODING_PCM_32BIT
            24 -> AudioFormat.ENCODING_PCM_24BIT_PACKED
            else -> AudioFormat.ENCODING_PCM_16BIT
        }

        val bitPerfectCandidates = supported.filter {
            it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
        }

        val chosen = bitPerfectCandidates.firstOrNull {
            it.format.sampleRate == sampleRateHz && it.format.encoding == preferredEncoding
        } ?: bitPerfectCandidates.firstOrNull {
            it.format.sampleRate == sampleRateHz
        } ?: bitPerfectCandidates.firstOrNull()

        if (chosen == null) {
            return BitPerfectResolution(
                isBitPerfectActive = false,
                targetDeviceId = device.id,
                fallbackDescription = "Oboe Exclusive (${device.productName})",
            )
        }

        val applied = runCatching {
            audioManager.setPreferredMixerAttributes(attributes, device, chosen)
        }.getOrDefault(false)

        return if (applied) {
            BitPerfectResolution(
                isBitPerfectActive = true,
                targetDeviceId = device.id,
                fallbackDescription = "Bit-Perfect Android 14+ (${device.productName})",
            )
        } else {
            BitPerfectResolution(
                isBitPerfectActive = false,
                targetDeviceId = device.id,
                fallbackDescription = "Oboe Exclusive (${device.productName})",
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun clearApi34Attributes() {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).forEach { device ->
            runCatching { audioManager.clearPreferredMixerAttributes(attributes, device) }
        }
    }
}
