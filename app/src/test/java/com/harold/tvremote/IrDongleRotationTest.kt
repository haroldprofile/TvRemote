package com.harold.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IrDongleRotationTest {

    @Test
    fun knownUsbIrTransceiversAreAccepted() {
        assertTrue(isSupportedUsbIrDevice(0x076D, 0x0006, 255, "Tiqiaa TView IR"))
        assertTrue(isSupportedUsbIrDevice(0x10C4, 0xEA60, 0, "CP2102 USB to UART"))
        assertTrue(isSupportedUsbIrDevice(0x1A86, 0x7523, 255, null))
        assertTrue(isSupportedUsbIrDevice(0x0403, 0x6001, 2, "FT232R USB"))
        assertTrue(isSupportedUsbIrDevice(0x045E, 0x006D, 3, "eHome Infrared"))
        assertTrue(isSupportedUsbIrDevice(0x16C0, 0x05DF, 3, "V-USB IR"))
    }

    @Test
    fun explicitIrProductNamesOnValidClassesAreAccepted() {
        assertTrue(isSupportedUsbIrDevice(0x1234, 0x0001, 3, "ElkSmart USB IR Blaster"))
        assertTrue(isSupportedUsbIrDevice(0x1234, 0x0002, 255, "USB Infrared Remote"))
        assertTrue(isSupportedUsbIrDevice(0x1234, 0x0003, 0, "ZazaMax IR"))
    }

    @Test
    fun nonIrUsbDevicesAndRejectedClassesAreRejected() {
        // Mass Storage (8), Hub (9), Video (14), Printer (7) rejected even if product name has IR words
        assertFalse(isSupportedUsbIrDevice(0x076D, 0x0001, 8, "USB Mass Storage IR"))
        assertFalse(isSupportedUsbIrDevice(0x1A86, 0x0001, 9, "USB Hub"))
        assertFalse(isSupportedUsbIrDevice(0x046D, 0x082D, 14, "IR Webcam"))
        assertFalse(isSupportedUsbIrDevice(0x03F0, 0x0001, 7, "Printer Remote"))

        // Generic VID without IR keyword is rejected; "Wired" must not falsely match "ir"
        assertFalse(isSupportedUsbIrDevice(0x046D, 0xC077, 3, "Wired USB Mouse"))
        assertFalse(isSupportedUsbIrDevice(0x18D1, 0x4EE7, 0, "Android Phone"))
        assertFalse(isSupportedUsbIrDevice(0x9999, 0x0001, 255, null))
    }

    @Test
    fun shouldRotate180FollowsAttachmentAndSettingTransitions() {
        // Detached -> never rotate
        assertFalse(shouldRotate180(dongleAttached = false, autoRotateEnabled = true))
        assertFalse(shouldRotate180(dongleAttached = false, autoRotateEnabled = false))

        // Attached + enabled -> rotate 180
        assertTrue(shouldRotate180(dongleAttached = true, autoRotateEnabled = true))

        // Attached + disabled -> revert to 0
        assertFalse(shouldRotate180(dongleAttached = true, autoRotateEnabled = false))
    }

    @Test
    fun irDongleStateDefaultsAreDetached() {
        val state = IrDongleState()
        assertFalse(state.attached)
        assertEquals(IrDongleKind.NONE, state.kind)
        assertEquals("", state.deviceName)
        assertFalse(state.supportsLearning)
    }
}
