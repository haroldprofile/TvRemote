package com.harold.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IrDatabaseAndControllerTest {

    private class FakeIrTransmitter(
        var emitterPresent: Boolean = true,
        var transmitResult: Boolean = true
    ) : IrTransmitter {
        data class Transmission(val frequencyHz: Int, val pattern: IntArray)

        val transmissions = mutableListOf<Transmission>()

        override fun hasEmitter(): Boolean = emitterPresent

        override fun transmit(frequencyHz: Int, pattern: IntArray): Boolean {
            transmissions.add(Transmission(frequencyHz, pattern))
            return transmitResult
        }
    }

    @Test
    fun allCategoriesHaveProfilesDefaultProfileAndFindProfile() {
        ApplianceCategory.values().forEach { category ->
            val profiles = IrDatabase.profilesFor(category)
            assertTrue("Category ${category.name} should have profiles", profiles.isNotEmpty())
            val def = IrDatabase.defaultProfile(category)
            assertEquals(profiles.first(), def)
            profiles.forEach { profile ->
                assertEquals(category, profile.category)
                assertEquals(profile, IrDatabase.findProfile(profile.id))
            }
        }
        assertNull(IrDatabase.findProfile("non_existent_profile_id"))
    }

    @Test
    fun philippineTvAndHouseholdProfilesExistAndEveryActionEncodesCleanly() {
        val requiredIds = listOf(
            // Philippine & common TVs
            "tv_tcl", "tv_samsung", "tv_coocaa", "tv_devant", "tv_astron", "tv_sony", "tv_philips",
            // Air conditioners
            "ac_carrier", "ac_daikin", "ac_lg", "ac_samsung", "ac_midea", "ac_panasonic", "ac_tcl",
            // Electric fans
            "fan_asahi", "fan_standard", "fan_kdk",
            // Audio / Soundbars
            "audio_samsung", "audio_sony", "audio_lg",
            // Philippine Set-Top Boxes
            "stb_cignal", "stb_skycable", "stb_dtv"
        )
        requiredIds.forEach { id ->
            assertNotNull("Expected profile $id to exist", IrDatabase.findProfile(id))
        }

        val allProfiles = ApplianceCategory.values().flatMap { IrDatabase.profilesFor(it) }
        allProfiles.forEach { profile ->
            assertTrue("Profile ${profile.id} should define at least one action", profile.actions.isNotEmpty())
            profile.actions.forEach { (action, spec) ->
                val sig0 = IrProtocol.encode(spec, toggle = false)
                assertTrue("${profile.id}/${action.name} freq out of range", sig0.frequencyHz in 20_000..60_000)
                assertTrue("${profile.id}/${action.name} empty pattern", sig0.pattern.isNotEmpty())
                assertTrue("${profile.id}/${action.name} non-positive duration", sig0.pattern.all { it > 0 })

                val sig1 = IrProtocol.encode(spec, toggle = true)
                assertTrue("${profile.id}/${action.name} toggle=true non-positive", sig1.pattern.all { it > 0 })
            }
        }
    }

    @Test
    fun toIrActionMapsAll30RemoteKeysIncludingEnterToOk() {
        assertEquals(30, RemoteKey.values().size)
        assertEquals(IrAction.OK, IrDatabase.toIrAction(RemoteKey.OK))
        assertEquals(IrAction.OK, IrDatabase.toIrAction(RemoteKey.ENTER))

        RemoteKey.values().forEach { key ->
            val mapped = IrDatabase.toIrAction(key)
            if (key == RemoteKey.ENTER) {
                assertEquals(IrAction.OK, mapped)
            } else {
                assertEquals(key.name, mapped.name)
            }
        }
    }

    @Test
    fun controllerWithEmitterTransmitsKeysActionsAndFlipsToggleOnlyOnSuccess() {
        val transmitter = FakeIrTransmitter(emitterPresent = true, transmitResult = true)
        val philipsProfile = IrDatabase.findProfile("tv_philips")!!
        val controller = IrBlasterController(transmitter, philipsProfile)

        val statuses = mutableListOf<String>()
        controller.onStatus = { statuses.add(it) }
        controller.connect()
        assertEquals(listOf("IR ready"), statuses)
        assertTrue(controller.hasHardware)

        // RC5 toggle starts at false, flips after successful transmit
        assertEquals(SendResult.Ok, controller.sendKey(RemoteKey.POWER))
        assertEquals(SendResult.Ok, controller.sendKey(RemoteKey.POWER))
        assertEquals(2, transmitter.transmissions.size)
        assertFalse(transmitter.transmissions[0].pattern.contentEquals(transmitter.transmissions[1].pattern))

        // Failed transmission returns NotSupported and does NOT flip toggle bit
        transmitter.transmitResult = false
        val failed = controller.sendKey(RemoteKey.POWER)
        assertTrue(failed is SendResult.NotSupported)
        assertEquals(3, transmitter.transmissions.size)

        transmitter.transmitResult = true
        assertEquals(SendResult.Ok, controller.sendKey(RemoteKey.POWER))
        assertEquals(4, transmitter.transmissions.size)
        // Since toggle stayed false across the failed transmission, transmission[3] equals transmission[0]
        assertTrue(transmitter.transmissions[0].pattern.contentEquals(transmitter.transmissions[3].pattern))

        // RC6 toggle flip check
        val rc6Profile = IrProfile(
            id = "test_rc6",
            brand = "Test RC6",
            category = ApplianceCategory.TV,
            description = "Test RC6 profile",
            actions = mapOf(IrAction.POWER to IrFrameSpec.Standard(IrEncoding.RC6, 0x04, 0x0C))
        )
        val rc6Tx = FakeIrTransmitter(emitterPresent = true, transmitResult = true)
        val rc6Controller = IrBlasterController(rc6Tx, rc6Profile)
        assertEquals(SendResult.Ok, rc6Controller.sendAction(IrAction.POWER))
        assertEquals(SendResult.Ok, rc6Controller.sendAction(IrAction.POWER))
        assertEquals(2, rc6Tx.transmissions.size)
        assertNotEquals(
            IrSignal(rc6Tx.transmissions[0].frequencyHz, rc6Tx.transmissions[0].pattern),
            IrSignal(rc6Tx.transmissions[1].frequencyHz, rc6Tx.transmissions[1].pattern)
        )

        // Unsupported action on profile does not call transmit
        val beforeCount = transmitter.transmissions.size
        assertTrue(controller.sendAction(IrAction.AC_SWING) is SendResult.NotSupported)
        assertEquals(beforeCount, transmitter.transmissions.size)

        // Non-IR TvController methods return NotSupported
        assertTrue(controller.sendText("hello") is SendResult.NotSupported)
        assertTrue(controller.moveCursor(5, -5) is SendResult.NotSupported)
        assertTrue(controller.launchApp("com.netflix.ninja") is SendResult.NotSupported)
        assertTrue(controller.listApps() is SendResult.NotSupported)
        assertEquals(beforeCount, transmitter.transmissions.size)
    }

    @Test
    fun controllerHandlesStatefulAcVsNonAcProfiles() {
        val transmitter = FakeIrTransmitter(emitterPresent = true, transmitResult = true)
        val tvProfile = IrDatabase.findProfile("tv_astron")!!
        val controller = IrBlasterController(transmitter, tvProfile)

        assertTrue(controller.sendAcState(true, 24, AcMode.COOL, AcFanSpeed.AUTO) is SendResult.NotSupported)
        assertEquals(0, transmitter.transmissions.size)

        val acProfile = IrDatabase.findProfile("ac_carrier")!!
        assertTrue(acProfile.usesStatefulAc)
        controller.profile = acProfile

        assertEquals(SendResult.Ok, controller.sendAcState(true, 22, AcMode.COOL, AcFanSpeed.MED))
        assertEquals(1, transmitter.transmissions.size)
        val expected = IrProtocol.buildAcStateSignal("ac_carrier", true, 22, AcMode.COOL, AcFanSpeed.MED)
        assertEquals(expected, IrSignal(transmitter.transmissions[0].frequencyHz, transmitter.transmissions[0].pattern))

        // Discrete AC actions (Swing, Timer) work on AC profile
        assertEquals(SendResult.Ok, controller.sendAction(IrAction.AC_SWING))
        assertEquals(SendResult.Ok, controller.sendAction(IrAction.AC_TIMER))
        assertEquals(3, transmitter.transmissions.size)
    }

    @Test
    fun controllerWithoutEmitterHandlesMissingHardwareGracefully() {
        val transmitter = FakeIrTransmitter(emitterPresent = false)
        val acProfile = IrDatabase.findProfile("ac_daikin")!!
        val controller = IrBlasterController(transmitter, acProfile)

        val statuses = mutableListOf<String>()
        controller.onStatus = { statuses.add(it) }
        controller.connect()

        assertFalse(controller.hasHardware)
        assertEquals(listOf("No IR emitter"), statuses)

        assertTrue(controller.sendKey(RemoteKey.POWER) is SendResult.NotSupported)
        assertTrue(controller.sendAction(IrAction.AC_SWING) is SendResult.NotSupported)
        assertTrue(controller.sendAcState(true, 24, AcMode.COOL, AcFanSpeed.AUTO) is SendResult.NotSupported)
        assertEquals(0, transmitter.transmissions.size)
    }

    @Test
    fun everyProfileHasUniqueIrFrameSpecsAcrossAllActions() {
        val allProfiles = ApplianceCategory.values().flatMap { IrDatabase.profilesFor(it) }
        allProfiles.forEach { profile ->
            val collisions = profile.actions.entries
                .groupBy({ it.value }, { it.key })
                .filterValues { it.size > 1 }
            assertTrue(
                "Duplicate IrFrameSpec in ${profile.id}: $collisions",
                collisions.isEmpty()
            )
        }
    }

    @Test
    fun controllerHandlesThrowingTransmitterGracefully() {
        val throwingEmitterCheck = object : IrTransmitter {
            override fun hasEmitter(): Boolean = throw RuntimeException("hardware check failed")
            override fun transmit(frequencyHz: Int, pattern: IntArray): Boolean = true
        }
        val acProfile = IrDatabase.findProfile("ac_carrier")!!
        val controller1 = IrBlasterController(throwingEmitterCheck, acProfile)
        val statuses = mutableListOf<String>()
        controller1.onStatus = { statuses.add(it) }
        controller1.connect()
        assertFalse(controller1.hasHardware)
        assertEquals(listOf("No IR emitter"), statuses)
        assertTrue(controller1.sendAction(IrAction.AC_SWING) is SendResult.NotSupported)
        assertTrue(controller1.sendAcState(true, 24, AcMode.COOL, AcFanSpeed.AUTO) is SendResult.NotSupported)

        val throwingTransmit = object : IrTransmitter {
            override fun hasEmitter(): Boolean = true
            override fun transmit(frequencyHz: Int, pattern: IntArray): Boolean =
                throw RuntimeException("transmit binder failure")
        }
        val controller2 = IrBlasterController(throwingTransmit, acProfile)
        assertTrue(controller2.hasHardware)
        assertTrue(controller2.sendAction(IrAction.AC_SWING) is SendResult.NotSupported)
        assertTrue(controller2.sendAcState(true, 24, AcMode.COOL, AcFanSpeed.AUTO) is SendResult.NotSupported)

        val tvProfile = IrDatabase.findProfile("tv_tcl")!!
        val controller3 = IrBlasterController(throwingTransmit, tvProfile)
        assertTrue(controller3.sendKey(RemoteKey.POWER) is SendResult.NotSupported)
    }

    @Test
    fun brandGroupsAndExpandedPhGlobalTemplatesAreUnique() {
        val allIds = ApplianceCategory.values().flatMap { IrDatabase.profilesFor(it) }.map { it.id }
        assertEquals("Duplicate IrProfile IDs found", allIds.size, allIds.toSet().size)

        val tvGroups = IrDatabase.brandGroupsFor(ApplianceCategory.TV).toMap()
        assertTrue((tvGroups["TCL"]?.size ?: 0) >= 4)
        assertTrue((tvGroups["Samsung"]?.size ?: 0) >= 2)
        assertTrue((tvGroups["Hisense"]?.size ?: 0) >= 2)
        assertNotNull(IrDatabase.findProfile("tv_sharp"))
        assertNotNull(IrDatabase.findProfile("tv_xiaomi"))
        assertNotNull(IrDatabase.findProfile("ac_koppel"))
        assertNotNull(IrDatabase.findProfile("ac_condura"))
        assertNotNull(IrDatabase.findProfile("ac_kolin"))
        assertNotNull(IrDatabase.findProfile("fan_dowell"))
        assertNotNull(IrDatabase.findProfile("audio_konzert"))
        assertNotNull(IrDatabase.findProfile("stb_affordabox"))
        assertNotNull(IrDatabase.findProfile("stb_tvplus"))
        assertNotNull(IrDatabase.findProfile("stb_gsat"))
    }
}
