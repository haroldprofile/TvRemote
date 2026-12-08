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

internal fun captureElkSmartLearnLoop(
    timeoutMs: Long,
    maxTimings: Int = AndroidIrLearningReceiver.MAX_CAPTURE_TIMINGS,
    idleGapMs: Long = AndroidIrLearningReceiver.CAPTURE_IDLE_GAP_MS,
    isCancelled: () -> Boolean,
    nowMs: () -> Long = { System.currentTimeMillis() },
    readChunk: (timeoutMs: Int) -> Pair<ByteArray, Int>?
): IntArray {
    val assembler = ElkSmartUsbProtocol.LearnedPacketAssembler(maxTimings)
    val deadline = nowMs() + timeoutMs.coerceAtLeast(500L)
    var lastDataAtMs = 0L
    var hasData = false

    while (!isCancelled() && nowMs() < deadline && !assembler.isComplete) {
        val remaining = (deadline - nowMs()).toInt().coerceIn(50, 200)
        val chunk = readChunk(remaining)
        val read = chunk?.second ?: -1
        if (read > 0) {
            assembler.feed(chunk!!.first, read)
            lastDataAtMs = nowMs()
            hasData = true
            if (assembler.isComplete) break
        } else if (hasData && assembler.timings.size >= 4 && (nowMs() - lastDataAtMs) >= idleGapMs) {
            break
        }
    }
    return assembler.timings.take(min(assembler.timings.size, maxTimings)).toIntArray()
}

class AndroidIrLearningReceiver(
    private val context: Context,
    private val dongleStateProvider: () -> IrDongleState
) : IrLearningReceiver {

    @Volatile
    private var cancelled = false

    @Volatile
    private var capturing = false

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

        if (!ElkSmartUsbLock.beginCaptureSession()) {
            return IrCaptureResult.Failed(ElkSmartUsbLock.BUSY_CAPTURING_MESSAGE)
        }

        cancelled = false
        capturing = true
        var lockHeld = true
        var connection: UsbDeviceConnection? = null
        var claimedInterface: UsbInterface? = null
        var outEndpoint: UsbEndpoint? = null
        var isElkSmart = false

        return try {
            connection = usbManager.openDevice(device)
                ?: return IrCaptureResult.Failed("Could not open the USB IR dongle.")
            activeConnection = connection

            val endpoints = findLearningEndpoints(device)
                ?: return IrCaptureResult.Failed("No readable USB IR receiver endpoint was found on this dongle.")
            claimedInterface = endpoints.iface
            if (!connection.claimInterface(claimedInterface, true)) {
                return IrCaptureResult.Failed("Could not claim the USB IR dongle interface.")
            }

            val inEndpoint = endpoints.inEp
            isElkSmart = device.vendorId == ElkSmartUsbProtocol.ELKSMART_VID ||
                device.productName?.lowercase()?.let {
                    it.contains("elksmart") || it.contains("ocrustar") || it.contains("smart ir blaster")
                } == true
            outEndpoint = if (isElkSmart) endpoints.outEp else null

            if (isElkSmart && outEndpoint != null) {
                drainStaleIn(connection, inEndpoint)
                // Full 3-step ElkSmart handshake (FCx4 -> ID -> FAx4 + 5ms/30ms drain), then LEARN_START (FEx4).
                val bufHs = ByteArray(maxOf(64, inEndpoint.maxPacketSize))
                for (attempt in 0 until 3) {
                    val sent = connection.bulkTransfer(outEndpoint, ElkSmartUsbProtocol.HANDSHAKE_REQUEST, 4, 250)
                    if (sent < 0) break
                    val r = connection.bulkTransfer(inEndpoint, bufHs, bufHs.size, 250)
                    if (r >= 4 && ElkSmartUsbProtocol.isHandshakeAck(bufHs, r)) {
                        connection.bulkTransfer(outEndpoint, ElkSmartUsbProtocol.HANDSHAKE_ACK, 4, 250)
                        try {
                            Thread.sleep(5L)
                        } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                        }
                        connection.bulkTransfer(inEndpoint, bufHs, bufHs.size, 30)
                        break
                    }
                }
                connection.bulkTransfer(outEndpoint, ElkSmartUsbProtocol.LEARN_START, 4, 250)
            }

            // Release ElkSmartUsbLock across the multi-second bulkTransfer(IN) read loop so
            // cancelCapture() never blocks and concurrent transmit() returns busy within 300 ms.
            ElkSmartUsbLock.unlockAfterCaptureSetup()
            lockHeld = false

            val buf = ByteArray(maxOf(64, inEndpoint.maxPacketSize))
            val clean: IntArray = if (isElkSmart) {
                captureElkSmartLearnLoop(
                    timeoutMs = timeoutMs,
                    maxTimings = MAX_CAPTURE_TIMINGS,
                    idleGapMs = CAPTURE_IDLE_GAP_MS,
                    isCancelled = { cancelled }
                ) { remainingTimeout ->
                    val r = connection.bulkTransfer(inEndpoint, buf, buf.size, remainingTimeout)
                    buf to r
                }
            } else {
                captureGenericLearnLoop(
                    connection = connection,
                    inEndpoint = inEndpoint,
                    buf = buf,
                    timeoutMs = timeoutMs
                )
            }

            if (cancelled) {
                IrCaptureResult.Failed("IR capture cancelled.")
            } else if (clean.isEmpty()) {
                IrCaptureResult.Failed("No IR signal detected before timeout. Aim closely at the USB IR receiver and try again.")
            } else {
                val detectedFreq = ElkSmartUsbProtocol.detectCarrierFrequencyHz(clean)
                IrCaptureResult.Captured(
                    signal = IrSignal(frequencyHz = detectedFreq, pattern = clean),
                    sourceLabel = device.productName?.takeIf { it.isNotBlank() } ?: "USB IR Dongle"
                )
            }
        } catch (e: SecurityException) {
            IrCaptureResult.Failed("USB permission denied for the IR dongle.")
        } catch (e: RuntimeException) {
            IrCaptureResult.Failed(e.message ?: "USB IR capture failed.")
        } finally {
            if (!lockHeld) {
                ElkSmartUsbLock.lockForCaptureTeardown()
            }
            try {
                if (isElkSmart && outEndpoint != null && connection != null && !cancelled) {
                    try {
                        connection.bulkTransfer(outEndpoint, ElkSmartUsbProtocol.LEARN_STOP, 4, 200)
                    } catch (_: RuntimeException) {
                    }
                }
                activeConnection = null
                capturing = false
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
            } finally {
                ElkSmartUsbLock.endCaptureSessionAndUnlock()
            }
        }
    }

    /** Non-blocking cancel-first: never acquires ElkSmartUsbLock. */
    override fun cancelCapture() {
        cancelled = true
        try {
            activeConnection?.close()
        } catch (_: RuntimeException) {
        }
    }

    private fun captureGenericLearnLoop(
        connection: UsbDeviceConnection,
        inEndpoint: UsbEndpoint,
        buf: ByteArray,
        timeoutMs: Long
    ): IntArray {
        val timings = mutableListOf<Int>()
        val deadline = System.currentTimeMillis() + timeoutMs.coerceAtLeast(500L)
        var lastDataAtMs = 0L
        var hasData = false
        while (!cancelled && System.currentTimeMillis() < deadline && timings.size < MAX_CAPTURE_TIMINGS) {
            val remaining = (deadline - System.currentTimeMillis()).toInt().coerceIn(50, 200)
            val read = connection.bulkTransfer(inEndpoint, buf, buf.size, remaining)
            if (read > 1) {
                decodeTimingChunk(buf, read, timings)
                lastDataAtMs = System.currentTimeMillis()
                hasData = true
                if (timings.size >= MAX_CAPTURE_TIMINGS) break
            } else if (hasData && timings.size >= 4 && (System.currentTimeMillis() - lastDataAtMs) >= CAPTURE_IDLE_GAP_MS) {
                break
            }
        }
        return timings.take(min(timings.size, MAX_CAPTURE_TIMINGS)).toIntArray()
    }

    private fun drainStaleIn(connection: UsbDeviceConnection, inEp: UsbEndpoint) {
        val drainBuf = ByteArray(maxOf(64, inEp.maxPacketSize))
        repeat(3) {
            val r = connection.bulkTransfer(inEp, drainBuf, drainBuf.size, 20)
            if (r <= 0) return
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
            val pi = PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            usbManager.requestPermission(device, pi)
        } catch (_: RuntimeException) {
        }
    }

    private data class LearningEndpoints(
        val iface: UsbInterface,
        val inEp: UsbEndpoint,
        val outEp: UsbEndpoint?,
        val priority: Int
    )

    private fun findLearningEndpoints(device: UsbDevice): LearningEndpoints? {
        var best: LearningEndpoints? = null
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            var bulkOut: UsbEndpoint? = null
            var bulkIn: UsbEndpoint? = null
            var intOut: UsbEndpoint? = null
            var intIn: UsbEndpoint? = null

            for (j in 0 until iface.endpointCount) {
                val ep = iface.getEndpoint(j)
                when (ep.type) {
                    UsbConstants.USB_ENDPOINT_XFER_BULK -> {
                        if (ep.direction == UsbConstants.USB_DIR_OUT && bulkOut == null) bulkOut = ep
                        if (ep.direction == UsbConstants.USB_DIR_IN && bulkIn == null) bulkIn = ep
                    }
                    UsbConstants.USB_ENDPOINT_XFER_INT -> {
                        if (ep.direction == UsbConstants.USB_DIR_OUT && intOut == null) intOut = ep
                        if (ep.direction == UsbConstants.USB_DIR_IN && intIn == null) intIn = ep
                    }
                }
            }

            val candidate = when {
                bulkIn != null && bulkOut != null -> LearningEndpoints(iface, bulkIn, bulkOut, priority = 1)
                bulkIn != null -> LearningEndpoints(iface, bulkIn, intOut, priority = 2)
                intIn != null && (bulkOut != null || intOut != null) ->
                    LearningEndpoints(iface, intIn, bulkOut ?: intOut, priority = 3)
                intIn != null -> LearningEndpoints(iface, intIn, null, priority = 4)
                else -> null
            }

            if (candidate != null && (best == null || candidate.priority < best.priority)) {
                best = candidate
                if (best.priority == 1) break
            }
        }
        return best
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
        internal const val MAX_CAPTURE_TIMINGS = 512
        internal const val CAPTURE_IDLE_GAP_MS = 200L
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
