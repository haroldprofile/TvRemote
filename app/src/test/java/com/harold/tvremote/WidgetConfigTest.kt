package com.harold.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetConfigTest {

    @Test
    fun widgetStylesIncludeLightDarkAndGlassmorphism() {
        assertEquals(
            listOf(WidgetStyle.LIGHT, WidgetStyle.DARK, WidgetStyle.GLASSMORPHISM),
            WidgetStyle.values().toList()
        )
    }

    @Test
    fun widgetConfigCodecRoundTripAndCorruptJsonResilience() {
        val original = WidgetConfig(
            appWidgetId = 42,
            deviceId = "wifi:TCL_GOOGLE_TV:192.168.1.50",
            style = WidgetStyle.GLASSMORPHISM
        )
        val json = WidgetConfigCodec.encode(original)
        val decoded = WidgetConfigCodec.decode(42, json)
        assertEquals(original, decoded)

        assertNull(WidgetConfigCodec.decode(42, null))
        assertNull(WidgetConfigCodec.decode(42, ""))
        assertNull(WidgetConfigCodec.decode(42, "{bad json"))
        assertNull(WidgetConfigCodec.decode(42, """{"deviceId":"","style":"LIGHT"}"""))

        // Unknown style falls back to DARK cleanly
        val fallbackStyle = WidgetConfigCodec.decode(7, """{"deviceId":"ir:r1","style":"NEON"}""")
        assertEquals(WidgetConfig(7, "ir:r1", WidgetStyle.DARK), fallbackStyle)
    }

    @Test
    fun plannerRoutesWifiCustomIrBluetoothAndNullDevices() {
        val wifiDevice = SavedDevice(
            id = SavedDevice.wifiId(Brand.TCL_GOOGLE_TV, "192.168.1.50"),
            name = "Living Room TV",
            type = SavedDeviceType.WIFI_TV,
            brand = Brand.TCL_GOOGLE_TV,
            host = "192.168.1.50"
        )
        val wifiPlan = WidgetCommandPlanner.plan(wifiDevice, WidgetAction.POWER)
        assertTrue(wifiPlan is WidgetExecutionPlan.WifiKey)
        assertEquals(RemoteKey.POWER, (wifiPlan as WidgetExecutionPlan.WifiKey).key)
        assertEquals(wifiDevice, wifiPlan.device)

        val btDevice = SavedDevice(
            id = SavedDevice.btId("AA:BB:CC:DD:EE:FF"),
            name = "BT TV",
            type = SavedDeviceType.BLUETOOTH_HID,
            btAddress = "AA:BB:CC:DD:EE:FF"
        )
        val btPlan = WidgetCommandPlanner.plan(btDevice, WidgetAction.MUTE)
        assertTrue(btPlan is WidgetExecutionPlan.OpenAppPrompt)

        val nullPlan = WidgetCommandPlanner.plan(null, WidgetAction.HOME)
        assertTrue(nullPlan is WidgetExecutionPlan.OpenAppPrompt)

        val pwrBtn = CustomIrButton("b1", "Main Power", 38_000, intArrayOf(9000, 4500), CustomIrButtonRole.POWER)
        val volUpBtn = CustomIrButton("b2", "Vol +", 38_000, intArrayOf(9000, 4500, 560), CustomIrButtonRole.VOLUME)
        val backBtn = CustomIrButton("b3", "Return", 38_000, intArrayOf(4500, 4500, 560), CustomIrButtonRole.NAV)
        val customRemote = CustomIrRemote("r1", "Fan", buttons = listOf(pwrBtn, volUpBtn, backBtn))
        val irDevice = SavedDevice(
            id = SavedDevice.irId("r1"),
            name = "Fan",
            type = SavedDeviceType.CUSTOM_IR,
            irRemoteId = "r1"
        )

        val irPowerPlan = WidgetCommandPlanner.plan(irDevice, WidgetAction.POWER, customRemote)
        assertEquals(WidgetExecutionPlan.CustomIrKey(irDevice, pwrBtn), irPowerPlan)

        val irVolPlan = WidgetCommandPlanner.plan(irDevice, WidgetAction.VOL_UP, customRemote)
        assertEquals(WidgetExecutionPlan.CustomIrKey(irDevice, volUpBtn), irVolPlan)

        val irBackPlan = WidgetCommandPlanner.plan(irDevice, WidgetAction.BACK, customRemote)
        assertEquals(WidgetExecutionPlan.CustomIrKey(irDevice, backBtn), irBackPlan)

        // Empty custom IR remote prompts user to open app
        val emptyIrPlan = WidgetCommandPlanner.plan(irDevice, WidgetAction.OK, CustomIrRemote("r1", "Fan", buttons = emptyList()))
        assertTrue(emptyIrPlan is WidgetExecutionPlan.OpenAppPrompt)
    }
}
