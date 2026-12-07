package com.harold.tvremote

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import kotlin.math.min

sealed class IrCaptureResult {
    data class Captured(val signal: IrSignal, val sourceLabel: String) : IrCaptureResult()
    data class NotSupported(val reason: String) : IrCaptureResult()
    data class Failed(val reason: String) : IrCaptureResult()
}

interface IrLearningReceiver {
    fun isLearningSupported(): Boolean
    fun capabilityMessage(): String
    fun captureSignal(timeoutMs: Long = 5_000L): IrCaptureResult
    fun cancelCapture() {}
}

class AndroidIrLearningReceiver(
    private val context: Context,
    private val dongleStateProvider: () -> IrDongleState
) : IrLearningReceiver {

    @Volatile
    private var cancelled = false

    @Volatile
    private var activeConnection: UsbDeviceConnection? = null

    override fun isLearningSupported(): Boolean =
        isLearningSupported(dongleStateProvider())

    override fun capabilityMessage(): String =
        capabilityMessage(dongleStateProvider())

    override fun captureSignal(timeoutMs: Long): IrCaptureResult {
        if (!isLearningSupported()) {
            return IrCaptureResult.NotSupported(TRANSMIT_ONLY_MESSAGE)
        }
        val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: return IrCaptureResult.NotSupported(TRANSMIT_ONLY_MESSAGE)
        val device = findLearningDevice(usbManager)
            ?: return IrCaptureResult.NotSupported(TRANSMIT_ONLY_MESSAGE)

        if (!usbManager.hasPermission(device)) {
            requestUsbPermission(usbManager, device)
            return IrCaptureResult.Failed("Grant USB permission for the IR dongle and tap Capture again.")
        }

        cancelled = false
        var connection: UsbDeviceConnection? = null
        var claimedInterface: UsbInterface? = null
        return try {
            connection = usbManager.openDevice(device)
                ?: return IrCaptureResult.Failed("Could not open the USB IR dongle.")
            activeConnection = connection
            val endpointPair = findInEndpoint(device)
                ?: return IrCaptureResult.Failed("No readable USB IR receiver endpoint was found on this dongle.")
            claimedInterface = endpointPair.first
            if (!connection.claimInterface(claimedInterface, true)) {
                return IrCaptureResult.Failed("Could not claim the USB IR dongle interface.")
            }
            val inEndpoint = endpointPair.second
            val isElkSmart = device.vendorId == ElkSmartUsbProtocol.ELKSMART_VID ||
                device.productName?.lowercase()?.let {
                    it.contains("elksmart") || it.contains("ocrustar") || it.contains("smart ir blaster")
                } == true
            val outEndpoint = if (isElkSmart) findOutEndpoint(claimedInterface) else null
            if (isElkSmart && outEndpoint != null) {
                // Full 3-step ElkSmart handshake (FCx4 -> ID -> FAx4), then start learning (FEx4).
                val bufHs = ByteArray(maxOf(64, inEndpoint.maxPacketSize))
                repeat(3) {
                    connection.bulkTransfer(outEndpoint, ElkSmartUsbProtocol.HANDSHAKE_REQUEST, 4, 250)
                    val r = connection.bulkTransfer(inEndpoint, bufHs, bufHs.size, 250)
                    if (r >= 4) {
                        connection.bulkTransfer(outEndpoint, ElkSmartUsbProtocol.HANDSHAKE_ACK, 4, 250)
                        return@repeat
                    }
                }
                connection.bulkTransfer(outEndpoint, ElkSmartUsbProtocol.LEARN_START, 4, 250)
            }
            val buf = ByteArray(maxOf(64, inEndpoint.maxPacketSize))
            val timings = mutableListOf<Int>()
            var elkCarry = 0
            val deadline = System.currentTimeMillis() + timeoutMs.coerceAtLeast(500L)
            try {
                while (!cancelled && System.currentTimeMillis() < deadline && timings.size < MAX_CAPTURE_TIMINGS) {
                    val remaining = (deadline - System.currentTimeMillis()).toInt().coerceIn(50, 400)
                    val read = connection.bulkTransfer(inEndpoint, buf, buf.size, remaining)
                    if (read > 0) {
                        if (isElkSmart) {
                            elkCarry = ElkSmartUsbProtocol.decodeLearnedChunk(buf, read, elkCarry, timings)
                        } else if (read > 1) {
                            decodeTimingChunk(buf, read, timings)
                        }
                        if (timings.size >= MAX_CAPTURE_TIMINGS) break
                    } else if (read <= 0 && timings.isNotEmpty()) {
                        break
                    }
                }
            } finally {
                if (isElkSmart && outEndpoint != null) {
                    try {
                        connection.bulkTransfer(outEndpoint, ElkSmartUsbProtocol.LEARN_STOP, 4, 200)
                    } catch (_: RuntimeException) {
                    }
                }
            }
            if (cancelled) {
                IrCaptureResult.Failed("IR capture cancelled.")
            } else if (timings.isEmpty()) {
                IrCaptureResult.Failed("No IR signal detected before timeout. Aim closely at the USB IR receiver and try again.")
            } else {
                val clean = timings.take(min(timings.size, MAX_CAPTURE_TIMINGS)).toIntArray()
                IrCaptureResult.Captured(
                    signal = IrSignal(frequencyHz = 38_000, pattern = clean),
                    sourceLabel = device.productName?.takeIf { it.isNotBlank() } ?: "USB IR Dongle"
                )
            }
        } catch (e: SecurityException) {
            IrCaptureResult.Failed("USB permission denied for the IR dongle.")
        } catch (e: RuntimeException) {
            IrCaptureResult.Failed(e.message ?: "USB IR capture failed.")
        } finally {
            activeConnection = null
            if (connection != null && claimedInterface != null) {
                try {
                    connection.releaseInterface(claimedInterface)
                } catch (_: RuntimeException) {
                }
            }
            try {
                connection?.close()
            } catch (_: RuntimeException) {
            }
        }
    }

    override fun cancelCapture() {
        cancelled = true
        try {
            activeConnection?.close()
        } catch (_: RuntimeException) {
        }
    }

    private fun findLearningDevice(usbManager: UsbManager): UsbDevice? {
        val devices = try {
            usbManager.deviceList?.values.orEmpty()
        } catch (_: RuntimeException) {
            emptyList()
        }
        return devices.firstOrNull { d ->
            IrDonglePolicy.isSupportedUsbIrDevice(d.vendorId, d.productId, d.deviceClass, d.productName) &&
                IrDonglePolicy.isUsbIrLearningCapable(d.vendorId, d.productName)
        }
    }

    private fun requestUsbPermission(usbManager: UsbManager, device: UsbDevice) {
        try {
            val intent = Intent(ACTION_USB_IR_PERMISSION).setPackage(context.packageName)
            val pi = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            usbManager.requestPermission(device, pi)
        } catch (_: RuntimeException) {
        }
    }

    private fun findOutEndpoint(iface: UsbInterface): UsbEndpoint? {
        for (e in 0 until iface.endpointCount) {
            val ep = iface.getEndpoint(e)
            if (ep.direction == UsbConstants.USB_DIR_OUT &&
                (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK || ep.type == UsbConstants.USB_ENDPOINT_XFER_INT)
            ) {
                return ep
            }
        }
        return null
    }

    private fun findInEndpoint(device: UsbDevice): Pair<UsbInterface, UsbEndpoint>? {
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            for (j in 0 until intf.endpointCount) {
                val ep = intf.getEndpoint(j)
                if (ep.direction == UsbConstants.USB_DIR_IN &&
                    (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK ||
                        ep.type == UsbConstants.USB_ENDPOINT_XFER_INT)
                ) {
                    return intf to ep
                }
            }
        }
        return null
    }

    private fun decodeTimingChunk(buf: ByteArray, length: Int, out: MutableList<Int>) {
        // Interpret pairs of little-endian 16-bit timing ticks (in ~16 us units or raw us if plausible).
        var idx = 0
        while (idx + 1 < length) {
            val raw = (buf[idx].toInt() and 0xFF) or ((buf[idx + 1].toInt() and 0xFF) shl 8)
            idx += 2
            val us = when {
                raw in 100..50_000 -> raw
                raw in 4..99 -> raw * 50
                else -> 0
            }
            if (us > 0) out.add(us)
        }
    }

    companion object {
        const val ACTION_USB_IR_PERMISSION = "com.harold.tvremote.USB_IR_PERMISSION"
        private const val MAX_CAPTURE_TIMINGS = 512
        const val TRANSMIT_ONLY_MESSAGE =
            "Built-in IR blasters and audio-jack attachments are transmit-only. " +
                "Connect a compatible USB IR learning dongle, or enter/import codes manually."

        fun isLearningSupported(dongleState: IrDongleState): Boolean =
            dongleState.attached && dongleState.kind == IrDongleKind.USB_OTG && dongleState.supportsLearning

        fun capabilityMessage(dongleState: IrDongleState): String = when {
            dongleState.attached && dongleState.kind == IrDongleKind.USB_OTG && dongleState.supportsLearning ->
                "USB learning IR dongle ready (${dongleState.deviceName}). Point the remote at the dongle and tap Capture."
            dongleState.attached && dongleState.kind == IrDongleKind.USB_OTG ->
                "Connected USB IR dongle (${dongleState.deviceName}) is transmit-only. Enter or import IR codes manually."
            else -> TRANSMIT_ONLY_MESSAGE
        }
    }
}
