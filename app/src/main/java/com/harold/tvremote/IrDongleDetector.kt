package com.harold.tvremote

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.core.content.ContextCompat

enum class IrDongleKind {
    NONE,
    USB_OTG,
    AUDIO_JACK
}

data class IrDongleState(
    val attached: Boolean = false,
    val kind: IrDongleKind = IrDongleKind.NONE,
    val deviceName: String = "",
    val supportsLearning: Boolean = false,
    val vendorId: Int = 0,
    val productId: Int = 0
)

object IrDonglePolicy {
    // USB device / interface classes
    private const val USB_CLASS_PER_INTERFACE = 0
    private const val USB_CLASS_COMM = 2
    private const val USB_CLASS_HID = 3
    private const val USB_CLASS_PRINTER = 7
    private const val USB_CLASS_MASS_STORAGE = 8
    private const val USB_CLASS_HUB = 9
    private const val USB_CLASS_VIDEO = 14
    private const val USB_CLASS_VENDOR_SPEC = 255

    private val REJECTED_USB_CLASSES = setOf(
        USB_CLASS_PRINTER,
        USB_CLASS_MASS_STORAGE,
        USB_CLASS_HUB,
        USB_CLASS_VIDEO
    )

    private val ALLOWED_USB_CLASSES = setOf(
        USB_CLASS_PER_INTERFACE,
        USB_CLASS_COMM,
        USB_CLASS_HID,
        USB_CLASS_VENDOR_SPEC
    )

    private val KNOWN_USB_IR_VIDS = setOf(
        0x045C, // ElkSmart / Ocrustar Smart IR Blaster
        0x076D, // Tiqiaa / ZazaRemote
        0x10C4, // Silicon Labs CP210x
        0x1A86, // WCH CH340 / CH341
        0x0403, // FTDI
        0x045E, // Microsoft / Tiqiaa eHome IR
        0x16C0  // V-USB IR
    )

    private val LEARNING_USB_IR_VIDS = setOf(
        0x045C, // ElkSmart / Ocrustar (experimental receiver support)
        0x076D,
        0x10C4,
        0x1A86,
        0x0403,
        0x16C0
    )

    private val IR_TOKEN_REGEX = Regex("(^|[^a-z0-9])ir([^a-z0-9]|$)", RegexOption.IGNORE_CASE)
    private val IR_KEYWORDS = listOf(
        "infrared",
        "tiqiaa",
        "elksmart",
        "ocrustar",
        "zaza",
        "blaster",
        "remote"
    )

    fun hasIrProductHint(productName: String?): Boolean {
        val name = productName?.trim().orEmpty()
        if (name.isEmpty()) return false
        val lower = name.lowercase()
        if (IR_KEYWORDS.any { lower.contains(it) }) return true
        return IR_TOKEN_REGEX.containsMatchIn(name)
    }

    fun isSupportedUsbIrDevice(
        vendorId: Int,
        @Suppress("UNUSED_PARAMETER") productId: Int,
        deviceClass: Int,
        productName: String?
    ): Boolean {
        if (deviceClass in REJECTED_USB_CLASSES) return false
        val hasHint = hasIrProductHint(productName)
        if (vendorId in KNOWN_USB_IR_VIDS) {
            return deviceClass in ALLOWED_USB_CLASSES || hasHint
        }
        return hasHint && deviceClass in ALLOWED_USB_CLASSES
    }

    fun isUsbIrLearningCapable(vendorId: Int, productName: String?): Boolean {
        if (vendorId in LEARNING_USB_IR_VIDS) return true
        val lower = productName?.lowercase().orEmpty()
        return lower.contains("tiqiaa") ||
            lower.contains("elksmart") ||
            lower.contains("ocrustar") ||
            lower.contains("zaza") ||
            lower.contains("learn")
    }

    fun shouldRotate180(dongleAttached: Boolean, autoRotateEnabled: Boolean): Boolean =
        dongleAttached && autoRotateEnabled
}

fun isSupportedUsbIrDevice(
    vendorId: Int,
    productId: Int,
    deviceClass: Int,
    productName: String?
): Boolean = IrDonglePolicy.isSupportedUsbIrDevice(vendorId, productId, deviceClass, productName)

fun shouldRotate180(dongleAttached: Boolean, autoRotateEnabled: Boolean): Boolean =
    IrDonglePolicy.shouldRotate180(dongleAttached, autoRotateEnabled)

class AndroidIrDongleMonitor(
    private val context: Context,
    private val onChanged: (IrDongleState) -> Unit
) {
    private val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            refresh()
        }
    }

    fun start() {
        refresh()
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(Intent.ACTION_HEADSET_PLUG)
        }
        try {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            registered = true
        } catch (_: RuntimeException) {
            registered = false
        }
    }

    fun stop() {
        if (!registered) return
        try {
            context.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
        } finally {
            registered = false
        }
    }

    fun currentState(): IrDongleState {
        val usb = findUsbIrDongle()
        if (usb != null) return usb
        val audio = findAudioJackIrDongle()
        if (audio != null) return audio
        return IrDongleState()
    }

    fun refresh() {
        onChanged(currentState())
    }

    private fun isUsbDeviceSupported(device: UsbDevice): Boolean {
        if (!isSupportedUsbIrDevice(device.vendorId, device.productId, device.deviceClass, device.productName)) {
            return false
        }
        if (device.deviceClass == 0 && device.interfaceCount > 0) {
            val anyAllowedInterface = (0 until device.interfaceCount).any { idx ->
                val cls = device.getInterface(idx).interfaceClass
                cls == 2 || cls == 3 || cls == 255
            }
            if (!anyAllowedInterface) return false
        }
        return true
    }

    private fun findUsbIrDongle(): IrDongleState? {
        val devices = try {
            usbManager?.deviceList?.values.orEmpty()
        } catch (_: RuntimeException) {
            emptyList()
        }
        val match = devices.firstOrNull { isUsbDeviceSupported(it) } ?: return null
        val name = match.productName?.takeIf { it.isNotBlank() }
            ?: "USB IR dongle (${"%04X".format(match.vendorId)}:${"%04X".format(match.productId)})"
        return IrDongleState(
            attached = true,
            kind = IrDongleKind.USB_OTG,
            deviceName = name,
            supportsLearning = IrDonglePolicy.isUsbIrLearningCapable(match.vendorId, match.productName),
            vendorId = match.vendorId,
            productId = match.productId
        )
    }

    private fun findAudioJackIrDongle(): IrDongleState? {
        val outputs = try {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        } catch (_: RuntimeException) {
            emptyArray()
        }
        val match = outputs.firstOrNull { info ->
            info.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                info.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                info.type == AudioDeviceInfo.TYPE_USB_HEADSET
        } ?: return null
        val name = match.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Audio-jack IR attachment"
        return IrDongleState(
            attached = true,
            kind = IrDongleKind.AUDIO_JACK,
            deviceName = name,
            supportsLearning = false
        )
    }
}
