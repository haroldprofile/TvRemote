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

data class UsbIrDiagnostics(
    val attached: Boolean = false,
    val deviceName: String = "",
    val vendorIdHex: String = "",
    val productIdHex: String = "",
    val hasPermission: Boolean = false,
    val statusText: String = "No USB IR dongle attached"
)

/**
 * Transmits IR signals over an attached USB OTG IR blaster dongle (ElkSmart / Ocrustar VID 0x045C
 * and compatible vendor-specific bulk USB IR dongles) using Android's UsbManager.
 */
class UsbIrTransmitter(private val context: Context) : IrTransmitter {

    companion object {
        const val ACTION_USB_IR_PERMISSION = "com.harold.tvremote.USB_IR_PERMISSION"
        private const val HANDSHAKE_TIMEOUT_MS = 250
        private const val TRANSFER_TIMEOUT_MS = 500
    }

    @Volatile
    private var lastErrorMessage: String? = null

    @Volatile
    private var lastHandshakeNote: String = ""

    private val usbManager: UsbManager?
        get() = try {
            context.getSystemService(Context.USB_SERVICE) as? UsbManager
        } catch (_: RuntimeException) {
            null
        }

    fun findUsbIrDevice(): UsbDevice? {
        val mgr = usbManager ?: return null
        val devices = try {
            mgr.deviceList?.values.orEmpty()
        } catch (_: RuntimeException) {
            emptyList()
        }
        return devices.firstOrNull { d ->
            IrDonglePolicy.isSupportedUsbIrDevice(d.vendorId, d.productId, d.deviceClass, d.productName)
        }
    }

    override fun hasEmitter(): Boolean = findUsbIrDevice() != null

    override fun lastError(): String? = lastErrorMessage

    fun hasPermission(): Boolean {
        val mgr = usbManager ?: return false
        val device = findUsbIrDevice() ?: return false
        return try {
            mgr.hasPermission(device)
        } catch (_: RuntimeException) {
            false
        }
    }

    fun requestPermission(): Boolean {
        val mgr = usbManager ?: return false
        val device = findUsbIrDevice() ?: return false
        return try {
            val intent = Intent(ACTION_USB_IR_PERMISSION).setPackage(context.packageName)
            val pi = PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            mgr.requestPermission(device, pi)
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    fun diagnostics(): UsbIrDiagnostics {
        val device = findUsbIrDevice() ?: return UsbIrDiagnostics()
        val permitted = hasPermission()
        val vid = "0x%04X".format(device.vendorId)
        val pid = "0x%04X".format(device.productId)
        val name = device.productName?.takeIf { it.isNotBlank() } ?: "USB IR Dongle"
        val status = when {
            !permitted -> "USB permission needed (tap Connect USB IR)"
            lastHandshakeNote.isNotEmpty() -> lastHandshakeNote
            else -> "USB IR connected ($vid:$pid)"
        }
        return UsbIrDiagnostics(
            attached = true,
            deviceName = name,
            vendorIdHex = vid,
            productIdHex = pid,
            hasPermission = permitted,
            statusText = status
        )
    }

    /**
     * Opens the attached USB IR dongle and runs the ElkSmart 0xFCx4 -> 0xFAx4 handshake.
     * If USB permission has not been granted yet, triggers the Android USB permission dialog.
     */
    fun testHandshake(): String {
        val mgr = usbManager ?: return "USB host service unavailable on this phone."
        val device = findUsbIrDevice() ?: return "No USB IR dongle detected."
        if (!mgr.hasPermission(device)) {
            requestPermission()
            val msg = "Allow USB permission for ${device.productName ?: "USB IR Dongle"}, then tap again."
            lastErrorMessage = msg
            lastHandshakeNote = "Waiting for USB permission"
            return msg
        }
        var connection: UsbDeviceConnection? = null
        var claimed: UsbInterface? = null
        return try {
            connection = mgr.openDevice(device)
                ?: return "Could not open USB IR dongle.".also { lastErrorMessage = it; lastHandshakeNote = it }
            val endpoints = findBulkEndpoints(device)
                ?: return "No USB bulk OUT endpoint found on this dongle.".also { lastErrorMessage = it; lastHandshakeNote = it }
            claimed = endpoints.iface
            if (!connection.claimInterface(claimed, true)) {
                return "Could not claim USB interface (close Ocrustar if it is holding the dongle)."
                    .also { lastErrorMessage = it; lastHandshakeNote = it }
            }
            val ack = performHandshake(connection, endpoints.outEp, endpoints.inEp)
            val note = if (ack) {
                "Handshake OK (FC -> ID -> FA ack) — ready"
            } else {
                "Connected (no handshake reply; will still attempt transmit)"
            }
            lastErrorMessage = null
            lastHandshakeNote = note
            note
        } catch (e: RuntimeException) {
            val msg = "USB IR error: ${e.message ?: e.javaClass.simpleName}"
            lastErrorMessage = msg
            lastHandshakeNote = msg
            msg
        } finally {
            releaseQuietly(connection, claimed)
        }
    }

    override fun transmit(frequencyHz: Int, pattern: IntArray): Boolean {
        val mgr = usbManager ?: run {
            lastErrorMessage = "USB host service is unavailable."
            return false
        }
        val device = findUsbIrDevice() ?: run {
            lastErrorMessage = "No USB IR dongle detected."
            return false
        }
        if (!mgr.hasPermission(device)) {
            requestPermission()
            lastErrorMessage = "Grant USB permission for the IR dongle and tap again."
            lastHandshakeNote = "Waiting for USB permission"
            return false
        }
        val frames = try {
            ElkSmartUsbProtocol.buildTransmitFrames(frequencyHz, pattern)
        } catch (e: IllegalArgumentException) {
            lastErrorMessage = e.message ?: "Invalid IR pattern."
            return false
        }

        var connection: UsbDeviceConnection? = null
        var claimed: UsbInterface? = null
        return try {
            connection = mgr.openDevice(device) ?: run {
                lastErrorMessage = "Could not open the USB IR dongle."
                return false
            }
            val endpoints = findBulkEndpoints(device) ?: run {
                lastErrorMessage = "USB IR dongle has no usable bulk OUT endpoint."
                return false
            }
            claimed = endpoints.iface
            if (!connection.claimInterface(claimed, true)) {
                lastErrorMessage = "Could not claim USB IR dongle (close Ocrustar if open)."
                return false
            }

            val ack = performHandshake(connection, endpoints.outEp, endpoints.inEp)
            if (ack) {
                lastHandshakeNote = "Handshake OK (FC -> ID -> FA ack) — ready"
            }

            for (frame in frames) {
                val written = connection.bulkTransfer(endpoints.outEp, frame, frame.size, TRANSFER_TIMEOUT_MS)
                if (written < 0) {
                    lastErrorMessage = "USB IR write failed (code $written)."
                    return false
                }
            }
            // Drain any brief post-transmit completion byte so the next press gets a clean handshake.
            endpoints.inEp?.let { inEp ->
                val ackBuf = ByteArray(maxOf(64, inEp.maxPacketSize))
                connection.bulkTransfer(inEp, ackBuf, ackBuf.size, 120)
            }
            lastErrorMessage = null
            true
        } catch (e: SecurityException) {
            lastErrorMessage = "USB permission denied for the IR dongle."
            false
        } catch (e: RuntimeException) {
            lastErrorMessage = "USB IR transmit failed: ${e.message ?: e.javaClass.simpleName}"
            false
        } finally {
            releaseQuietly(connection, claimed)
        }
    }

    private data class BulkEndpoints(
        val iface: UsbInterface,
        val outEp: UsbEndpoint,
        val inEp: UsbEndpoint?
    )

    private fun findBulkEndpoints(device: UsbDevice): BulkEndpoints? {
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            var outEp: UsbEndpoint? = null
            var inEp: UsbEndpoint? = null
            for (e in 0 until iface.endpointCount) {
                val ep = iface.getEndpoint(e)
                val isBulkOrInt = ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK ||
                    ep.type == UsbConstants.USB_ENDPOINT_XFER_INT
                if (!isBulkOrInt) continue
                if (ep.direction == UsbConstants.USB_DIR_OUT && outEp == null) outEp = ep
                if (ep.direction == UsbConstants.USB_DIR_IN && inEp == null) inEp = ep
            }
            if (outEp != null) return BulkEndpoints(iface, outEp, inEp)
        }
        return null
    }

    /**
     * Full 3-step ElkSmart handshake:
     * 1) Host sends FC FC FC FC
     * 2) Dongle replies with ID/echo bytes (>= 4 bytes)
     * 3) Host sends FA FA FA FA so the dongle unlocks transmit & learn commands.
     */
    private fun performHandshake(
        connection: UsbDeviceConnection,
        outEp: UsbEndpoint,
        inEp: UsbEndpoint?
    ): Boolean {
        val req = ElkSmartUsbProtocol.HANDSHAKE_REQUEST
        val ack = ElkSmartUsbProtocol.HANDSHAKE_ACK
        repeat(3) {
            val sent = connection.bulkTransfer(outEp, req, req.size, HANDSHAKE_TIMEOUT_MS)
            if (sent < 0) return false
            if (inEp != null) {
                val buf = ByteArray(maxOf(64, inEp.maxPacketSize))
                val read = connection.bulkTransfer(inEp, buf, buf.size, HANDSHAKE_TIMEOUT_MS)
                if (read >= 4) {
                    connection.bulkTransfer(outEp, ack, ack.size, HANDSHAKE_TIMEOUT_MS)
                    return true
                }
            } else {
                connection.bulkTransfer(outEp, ack, ack.size, HANDSHAKE_TIMEOUT_MS)
                return true
            }
        }
        return false
    }

    private fun releaseQuietly(connection: UsbDeviceConnection?, iface: UsbInterface?) {
        if (connection != null && iface != null) {
            try {
                connection.releaseInterface(iface)
            } catch (_: RuntimeException) {
            }
        }
        try {
            connection?.close()
        } catch (_: RuntimeException) {
        }
    }
}

/**
 * Uses the phone's built-in ConsumerIrManager when present, and seamlessly uses an attached
 * USB OTG IR blaster dongle (ElkSmart / Ocrustar) when the phone has no built-in emitter.
 */
class HybridIrTransmitter(context: Context) : IrTransmitter {
    private val builtIn = AndroidIrTransmitter(context)
    val usb = UsbIrTransmitter(context)

    override fun hasEmitter(): Boolean = builtIn.hasEmitter() || usb.hasEmitter()

    fun hasBuiltInEmitter(): Boolean = builtIn.hasEmitter()

    override fun lastError(): String? = usb.lastError()

    override fun transmit(frequencyHz: Int, pattern: IntArray): Boolean {
        if (builtIn.hasEmitter()) {
            return builtIn.transmit(frequencyHz, pattern)
        }
        if (usb.hasEmitter()) {
            return usb.transmit(frequencyHz, pattern)
        }
        return false
    }
}
