package com.harold.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteRoutingLogicTest {

    @Test
    fun resolveIrProfileReturnsValidSavedOrFallsBackToCategoryDefault() {
        ApplianceCategory.values().forEach { category ->
            val expectedDefault = IrDatabase.defaultProfile(category)
            assertEquals(expectedDefault, RemoteViewModel.resolveIrProfile(category, null))
            assertEquals(expectedDefault, RemoteViewModel.resolveIrProfile(category, "unknown_id"))

            val profiles = IrDatabase.profilesFor(category)
            val last = profiles.last()
            assertEquals(last, RemoteViewModel.resolveIrProfile(category, last.id))
        }

        // Saved ID from another category must fall back to the requested category's default
        assertEquals(
            IrDatabase.defaultProfile(ApplianceCategory.AIR_CONDITIONER),
            RemoteViewModel.resolveIrProfile(ApplianceCategory.AIR_CONDITIONER, "tv_samsung")
        )
        assertEquals(
            IrDatabase.defaultProfile(ApplianceCategory.TV),
            RemoteViewModel.resolveIrProfile(ApplianceCategory.TV, "ac_carrier")
        )
    }

    @Test
    fun tvProfileForBrandMapsAllBrandsToExpectedTvProfile() {
        val expected = mapOf(
            Brand.SAMSUNG to "tv_samsung",
            Brand.TCL_GOOGLE_TV to "tv_tcl",
            Brand.COOCAA to "tv_coocaa",
            Brand.DEVANT to "tv_devant",
            Brand.PHILIPS to "tv_philips",
            Brand.SONY to "tv_sony",
            Brand.GENERIC_ANDROID_TV to "tv_generic",
            Brand.ASTRON to "tv_astron"
        )
        assertEquals(Brand.values().toSet(), expected.keys)

        Brand.values().forEach { brand ->
            val profile = RemoteViewModel.tvProfileForBrand(brand)
            assertEquals(ApplianceCategory.TV, profile.category)
            assertEquals("tvProfileForBrand(${brand.name})", expected.getValue(brand), profile.id)
        }
    }

    @Test
    fun isStatusConnectedRecognizesOnlyPairedAndIrReady() {
        assertTrue(RemoteViewModel.isStatusConnected("Paired"))
        assertTrue(RemoteViewModel.isStatusConnected("IR ready"))

        listOf(
            "Not connected",
            "IR mode required",
            "No IR emitter",
            "Failed: timeout",
            "Connecting...",
            "Waiting for the TV",
            ""
        ).forEach { status ->
            assertFalse("Expected false for '$status'", RemoteViewModel.isStatusConnected(status))
        }
    }

    @Test
    fun shouldAutoConnectRespectsModeAndAddresses() {
        // IR always auto-connects even with blank addresses
        assertTrue(RemoteViewModel.shouldAutoConnect(ConnectionMode.IR, "", ""))
        assertTrue(RemoteViewModel.shouldAutoConnect(ConnectionMode.IR, "   ", "   "))
        assertTrue(RemoteViewModel.shouldAutoConnect(ConnectionMode.IR, "192.168.1.10", "AA:BB:CC:DD:EE:FF"))

        // WIFI requires non-blank IP
        assertFalse(RemoteViewModel.shouldAutoConnect(ConnectionMode.WIFI, "", "AA:BB:CC:DD:EE:FF"))
        assertFalse(RemoteViewModel.shouldAutoConnect(ConnectionMode.WIFI, "   ", ""))
        assertTrue(RemoteViewModel.shouldAutoConnect(ConnectionMode.WIFI, "192.168.1.10", ""))

        // BLUETOOTH requires non-blank btAddress
        assertFalse(RemoteViewModel.shouldAutoConnect(ConnectionMode.BLUETOOTH, "192.168.1.10", ""))
        assertFalse(RemoteViewModel.shouldAutoConnect(ConnectionMode.BLUETOOTH, "", "   "))
        assertTrue(RemoteViewModel.shouldAutoConnect(ConnectionMode.BLUETOOTH, "", "AA:BB:CC:DD:EE:FF"))
    }

    @Test
    fun acHelpersClampTempAndCycleModesAndFanSpeeds() {
        assertEquals(25, RemoteViewModel.nextAcTemp(24, 1))
        assertEquals(23, RemoteViewModel.nextAcTemp(24, -1))
        assertEquals(AC_TEMP_MIN, RemoteViewModel.nextAcTemp(AC_TEMP_MIN, -1))
        assertEquals(AC_TEMP_MIN, RemoteViewModel.nextAcTemp(18, -10))
        assertEquals(AC_TEMP_MAX, RemoteViewModel.nextAcTemp(AC_TEMP_MAX, 1))
        assertEquals(AC_TEMP_MAX, RemoteViewModel.nextAcTemp(28, 10))

        assertEquals(AcMode.COOL, RemoteViewModel.nextAcMode(AcMode.AUTO))
        assertEquals(AcMode.DRY, RemoteViewModel.nextAcMode(AcMode.COOL))
        assertEquals(AcMode.FAN, RemoteViewModel.nextAcMode(AcMode.DRY))
        assertEquals(AcMode.AUTO, RemoteViewModel.nextAcMode(AcMode.FAN))

        assertEquals(AcFanSpeed.LOW, RemoteViewModel.nextAcFanSpeed(AcFanSpeed.AUTO))
        assertEquals(AcFanSpeed.MED, RemoteViewModel.nextAcFanSpeed(AcFanSpeed.LOW))
        assertEquals(AcFanSpeed.HIGH, RemoteViewModel.nextAcFanSpeed(AcFanSpeed.MED))
        assertEquals(AcFanSpeed.AUTO, RemoteViewModel.nextAcFanSpeed(AcFanSpeed.HIGH))
    }

    @Test
    fun wifiConnectErrorPrioritizesIrOnlyBrandOverBlankIp() {
        val expectedAstronNotice = RemoteViewModel.irOnlyNotice(Brand.ASTRON)
        assertEquals("IR mode required" to expectedAstronNotice, RemoteViewModel.wifiConnectError(Brand.ASTRON, ""))
        assertEquals("IR mode required" to expectedAstronNotice, RemoteViewModel.wifiConnectError(Brand.ASTRON, "   "))
        assertEquals("IR mode required" to expectedAstronNotice, RemoteViewModel.wifiConnectError(Brand.ASTRON, "192.168.1.50"))

        listOf(Brand.SAMSUNG, Brand.TCL_GOOGLE_TV, Brand.SONY, Brand.GENERIC_ANDROID_TV).forEach { wifiBrand ->
            assertEquals("Enter the TV address in Settings" to "", RemoteViewModel.wifiConnectError(wifiBrand, ""))
            assertEquals("Enter the TV address in Settings" to "", RemoteViewModel.wifiConnectError(wifiBrand, "   "))
            assertEquals(null, RemoteViewModel.wifiConnectError(wifiBrand, "192.168.1.50"))
            assertEquals(null, RemoteViewModel.wifiConnectError(wifiBrand, " 192.168.1.50 "))
        }
    }

    @Test
    fun matchedTemplateMaterializesSavedDeviceAndPreservesCategoryRouting() {
        val tclRca = IrDatabase.brandGroupsFor(ApplianceCategory.TV)
            .first { it.first == "TCL" }
            .second
            .first { p -> p.actions.values.any { it is IrFrameSpec.Standard && it.encoding == IrEncoding.RCA_56 } }

        val customRemote = IrSetupHelpers.buildCustomIrRemoteForProfile(tclRca)
        val savedDevice = SavedDevice(
            id = SavedDevice.irId(customRemote.id),
            name = customRemote.name,
            type = SavedDeviceType.CUSTOM_IR,
            irRemoteId = customRemote.id,
            lastUsedMs = 1234L
        )
        val updatedDevices = SavedDeviceCodec.upsert(emptyList(), savedDevice)
        assertEquals(1, updatedDevices.size)
        assertEquals(SavedDeviceType.CUSTOM_IR, updatedDevices.single().type)
        assertEquals(customRemote.id, updatedDevices.single().irRemoteId)
        assertEquals(tclRca, RemoteViewModel.resolveIrProfile(ApplianceCategory.TV, tclRca.id))
        // Saving a TV template does not alter AC default routing
        assertEquals(
            IrDatabase.defaultProfile(ApplianceCategory.AIR_CONDITIONER),
            RemoteViewModel.resolveIrProfile(ApplianceCategory.AIR_CONDITIONER, tclRca.id)
        )
    }
}
