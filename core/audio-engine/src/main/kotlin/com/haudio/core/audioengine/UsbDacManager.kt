package com.haudio.core.audioengine

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

public data class UsbAudioEndpointDescriptor(
    public val deviceName: String,
    public val vendorId: Int,
    public val productId: Int,
    public val interfaceNumber: Int,
    public val alternateSetting: Int,
    public val endpointAddress: Int,
    public val maxPacketSize: Int,
    public val bitDepth: Int,
    public val sampleRates: List<Int>,
    public val clockSourceId: Int,
    public val featureUnitId: Int,
    public val isUac2: Boolean,
)

public data class ConnectedOutputRoute(
    public val deviceKey: String,
    public val displayName: String,
    public val isUsbDac: Boolean,
    public val usbDevice: UsbDevice? = null,
)

@Singleton
public class UsbDacManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _connectedUsbDevice = MutableStateFlow<UsbDevice?>(null)
    public val connectedUsbDevice: StateFlow<UsbDevice?> = _connectedUsbDevice.asStateFlow()

    private var activeConnection: UsbDeviceConnection? = null
    private var receiverRegistered = false
    private var onDisconnectListener: (() -> Unit)? = null
    private var onPermissionGrantedListener: ((UsbDevice) -> Unit)? = null

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val device: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent?.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent?.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }

            when (intent?.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    if (device != null && isAudioDevice(device)) {
                        _connectedUsbDevice.value = device
                    }
                }

                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    if (device != null && device.deviceId == _connectedUsbDevice.value?.deviceId) {
                        closeActiveConnection()
                        _connectedUsbDevice.value = findAttachedAudioDac()
                        onDisconnectListener?.invoke()
                    }
                }

                ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    if (granted && device != null && isAudioDevice(device)) {
                        _connectedUsbDevice.value = device
                        onPermissionGrantedListener?.invoke(device)
                    }
                }
            }
        }
    }

    public fun register(
        onUsbDisconnected: () -> Unit,
        onPermissionGranted: (UsbDevice) -> Unit = {},
    ) {
        onDisconnectListener = onUsbDisconnected
        onPermissionGrantedListener = onPermissionGranted
        _connectedUsbDevice.value = findAttachedAudioDac()

        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
                addAction(ACTION_USB_PERMISSION)
            }
            ContextCompat.registerReceiver(
                context,
                usbReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true
        }
    }

    public fun unregister() {
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(usbReceiver) }
            receiverRegistered = false
        }
        closeActiveConnection()
    }

    public fun findAttachedAudioDac(): UsbDevice? =
        usbManager.deviceList.values.firstOrNull(::isAudioDevice)

    public fun hasPermission(device: UsbDevice): Boolean =
        usbManager.hasPermission(device)

    public fun requestPermission(device: UsbDevice) {
        val intent = Intent(ACTION_USB_PERMISSION).setPackage(context.packageName)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getBroadcast(context, 0, intent, flags)
        usbManager.requestPermission(device, pendingIntent)
    }

    public fun openConnection(device: UsbDevice): Pair<UsbDeviceConnection, UsbAudioEndpointDescriptor>? {
        if (!usbManager.hasPermission(device)) return null
        closeActiveConnection()
        val conn = usbManager.openDevice(device) ?: return null
        val descriptor = parseAudioDescriptors(device, conn.rawDescriptors)
        if (descriptor == null) {
            conn.close()
            return null
        }
        activeConnection = conn
        return conn to descriptor
    }

    public fun closeActiveConnection() {
        runCatching { activeConnection?.close() }
        activeConnection = null
    }

    public fun resolveActiveOutputRoute(): ConnectedOutputRoute {
        val attachedUsb = _connectedUsbDevice.value ?: findAttachedAudioDac()
        if (attachedUsb != null) {
            val label = attachedUsb.productName?.takeIf { it.isNotBlank() } ?: "USB DAC"
            val vidPid = String.format(java.util.Locale.ROOT, "%04X:%04X", attachedUsb.vendorId, attachedUsb.productId)
            return ConnectedOutputRoute(
                deviceKey = "usb_$vidPid",
                displayName = "$label ($vidPid)",
                isUsbDac = true,
                usbDevice = attachedUsb,
            )
        }

        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val bt = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
        if (bt != null) {
            val addr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) bt.address else ""
            val suffix = addr.ifBlank { bt.productName.toString() }
            return ConnectedOutputRoute(
                deviceKey = "bt_$suffix",
                displayName = bt.productName.toString().ifBlank { "Bluetooth Audio" },
                isUsbDac = false,
            )
        }

        val wired = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
        }
        if (wired != null) {
            return ConnectedOutputRoute(
                deviceKey = "wired_headset",
                displayName = wired.productName.toString().ifBlank { "Проводные наушники" },
                isUsbDac = false,
            )
        }

        return ConnectedOutputRoute(
            deviceKey = "speaker",
            displayName = "Динамик устройства",
            isUsbDac = false,
        )
    }

    private fun isAudioDevice(device: UsbDevice): Boolean {
        for (i in 0 until device.interfaceCount) {
            if (device.getInterface(i).interfaceClass == UsbConstants.USB_CLASS_AUDIO) {
                return true
            }
        }
        return false
    }

    private fun parseAudioDescriptors(
        device: UsbDevice,
        raw: ByteArray?,
    ): UsbAudioEndpointDescriptor? {
        // Fallback from Android UsbInterface metadata if rawDescriptors unavailable
        if (raw == null || raw.isEmpty()) {
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                if (iface.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
                    iface.interfaceSubclass == USB_SUBCLASS_AUDIOSTREAMING &&
                    iface.endpointCount > 0
                ) {
                    val ep = iface.getEndpoint(0)
                    return UsbAudioEndpointDescriptor(
                        deviceName = device.productName ?: "USB DAC",
                        vendorId = device.vendorId,
                        productId = device.productId,
                        interfaceNumber = iface.id,
                        alternateSetting = iface.alternateSetting,
                        endpointAddress = ep.address,
                        maxPacketSize = ep.maxPacketSize.coerceAtLeast(192),
                        bitDepth = 16,
                        sampleRates = listOf(44_100, 48_000, 96_000),
                        clockSourceId = 0,
                        featureUnitId = 0,
                        isUac2 = false,
                    )
                }
            }
            return null
        }

        var currentIface = -1
        var currentAlt = 0
        var currentSubclass = 0
        var currentProtocol = 0
        var isUac2 = false
        var clockSourceId = 0
        var featureUnitId = 0
        var bitDepth = 16
        val sampleRates = mutableListOf<Int>()
        var bestDescriptor: UsbAudioEndpointDescriptor? = null

        var idx = 0
        while (idx + 2 <= raw.size) {
            val len = raw[idx].toInt() and 0xFF
            if (len < 2 || idx + len > raw.size) break
            val type = raw[idx + 1].toInt() and 0xFF

            when (type) {
                DESC_TYPE_INTERFACE -> if (len >= 9) {
                    val cls = raw[idx + 5].toInt() and 0xFF
                    if (cls == UsbConstants.USB_CLASS_AUDIO) {
                        currentIface = raw[idx + 2].toInt() and 0xFF
                        currentAlt = raw[idx + 3].toInt() and 0xFF
                        currentSubclass = raw[idx + 6].toInt() and 0xFF
                        currentProtocol = raw[idx + 7].toInt() and 0xFF
                        isUac2 = isUac2 || (currentProtocol == 0x20)
                    } else {
                        currentIface = -1
                    }
                }

                DESC_TYPE_CS_INTERFACE -> if (currentIface >= 0 && len >= 4) {
                    val csSubtype = raw[idx + 2].toInt() and 0xFF
                    if (currentSubclass == USB_SUBCLASS_AUDIOCONTROL) {
                        if (isUac2 && csSubtype == UAC2_CS_CLOCK_SOURCE && len >= 4) {
                            clockSourceId = raw[idx + 3].toInt() and 0xFF
                        } else if (csSubtype == UAC_CS_FEATURE_UNIT && len >= 4) {
                            featureUnitId = raw[idx + 3].toInt() and 0xFF
                        }
                    } else if (currentSubclass == USB_SUBCLASS_AUDIOSTREAMING) {
                        if (csSubtype == UAC_AS_FORMAT_TYPE && len >= 7) {
                            if (isUac2 && len >= 6) {
                                val subslotSize = raw[idx + 4].toInt() and 0xFF
                                val res = raw[idx + 5].toInt() and 0xFF
                                bitDepth = if (res in 16..32) res else (subslotSize * 8)
                            } else if (!isUac2 && len >= 8) {
                                val res = raw[idx + 6].toInt() and 0xFF
                                if (res in 16..32) bitDepth = res
                                val rateCount = raw[idx + 7].toInt() and 0xFF
                                for (r in 0 until rateCount) {
                                    val base = idx + 8 + r * 3
                                    if (base + 2 < idx + len) {
                                        val hz = (raw[base].toInt() and 0xFF) or
                                            ((raw[base + 1].toInt() and 0xFF) shl 8) or
                                            ((raw[base + 2].toInt() and 0xFF) shl 16)
                                        if (hz > 0) sampleRates += hz
                                    }
                                }
                            }
                        }
                    }
                }

                DESC_TYPE_ENDPOINT -> if (currentIface >= 0 &&
                    currentSubclass == USB_SUBCLASS_AUDIOSTREAMING &&
                    currentAlt > 0 &&
                    len >= 7
                ) {
                    val epAddr = raw[idx + 2].toInt() and 0xFF
                    val attrs = raw[idx + 3].toInt() and 0x03
                    val isOut = (epAddr and 0x80) == 0
                    val isIso = attrs == 0x01
                    if (isOut && isIso) {
                        val maxPacket = (raw[idx + 4].toInt() and 0xFF) or
                            ((raw[idx + 5].toInt() and 0xFF) shl 8)
                        val candidate = UsbAudioEndpointDescriptor(
                            deviceName = device.productName ?: "USB DAC",
                            vendorId = device.vendorId,
                            productId = device.productId,
                            interfaceNumber = currentIface,
                            alternateSetting = currentAlt,
                            endpointAddress = epAddr,
                            maxPacketSize = maxPacket.coerceAtLeast(192),
                            bitDepth = bitDepth,
                            sampleRates = sampleRates.ifEmpty { listOf(44_100, 48_000, 96_000, 192_000) },
                            clockSourceId = clockSourceId,
                            featureUnitId = featureUnitId,
                            isUac2 = isUac2,
                        )
                        if (bestDescriptor == null || candidate.bitDepth >= bestDescriptor.bitDepth) {
                            bestDescriptor = candidate
                        }
                    }
                }
            }
            idx += len
        }
        return bestDescriptor
    }

    public companion object {
        public const val ACTION_USB_PERMISSION: String = "com.haudio.USB_DAC_PERMISSION"
        private const val USB_SUBCLASS_AUDIOCONTROL = 1
        private const val USB_SUBCLASS_AUDIOSTREAMING = 2
        private const val DESC_TYPE_INTERFACE = 0x04
        private const val DESC_TYPE_ENDPOINT = 0x05
        private const val DESC_TYPE_CS_INTERFACE = 0x24
        private const val UAC_CS_FEATURE_UNIT = 0x06
        private const val UAC2_CS_CLOCK_SOURCE = 0x0A
        private const val UAC_AS_FORMAT_TYPE = 0x02
    }
}
