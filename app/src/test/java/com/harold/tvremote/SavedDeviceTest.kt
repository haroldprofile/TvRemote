package com.harold.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedDeviceTest {

    @Test
    fun deterministicIdsNormalizeInputs() {
        assertEquals("wifi:TCL_GOOGLE_TV:192.168.1.50", SavedDevice.wifiId(Brand.TCL_GOOGLE_TV, " 192.168.1.50 "))
        assertEquals("bt:AA:BB:CC:DD:EE:FF", SavedDevice.btId(" aa:bb:cc:dd:ee:ff "))
        assertEquals("ir:custom_1", SavedDevice.irId(" custom_1 "))
    }

    @Test
    fun codecRoundTripAcrossAllDeviceTypes() {
        val wifi = SavedDevice(
            id = SavedDevice.wifiId(Brand.TCL_GOOGLE_TV, "192.168.1.50"),
            name = "Living Room TCL",
            type = SavedDeviceType.WIFI_TV,
            brand = Brand.TCL_GOOGLE_TV,
            host = "192.168.1.50",
            lastUsedMs = 1000L
        )
        val bt = SavedDevice(
            id = SavedDevice.btId("aa:bb:cc:dd:ee:ff"),
            name = "Bedroom TV BT",
            type = SavedDeviceType.BLUETOOTH_HID,
            btAddress = "AA:BB:CC:DD:EE:FF",
            btMouse = true,
            lastUsedMs = 2000L
        )
        val ir = SavedDevice(
            id = SavedDevice.irId("fan_1"),
            name = "Standing Fan",
            type = SavedDeviceType.CUSTOM_IR,
            irRemoteId = "fan_1",
            lastUsedMs = 3000L
        )

        val encoded = SavedDeviceCodec.encode(listOf(wifi, bt, ir))
        val decoded = SavedDeviceCodec.decode(encoded)
        assertEquals(listOf(wifi, bt, ir), decoded)
    }

    @Test
    fun codecSkipsMalformedEntriesAndNeverThrowsOnCorruptJson() {
        assertTrue(SavedDeviceCodec.decode(null).isEmpty())
        assertTrue(SavedDeviceCodec.decode("").isEmpty())
        assertTrue(SavedDeviceCodec.decode("{corrupt").isEmpty())

        val mixedJson = """
            [
              "not an object",
              {"id": "", "name": "Missing ID", "type": "WIFI_TV", "brand": "SAMSUNG", "host": "10.0.0.1"},
              {"id": "bad_type", "name": "Bad Type", "type": "UNKNOWN"},
              {"id": "bad_wifi", "name": "No Host", "type": "WIFI_TV", "brand": "SAMSUNG", "host": ""},
              {"id": "bad_bt", "name": "No Addr", "type": "BLUETOOTH_HID", "btAddress": ""},
              {"id": "bad_ir", "name": "No Remote", "type": "CUSTOM_IR", "irRemoteId": ""},
              {"id": "wifi:SAMSUNG:192.168.1.10", "name": "Samsung Den", "type": "WIFI_TV", "brand": "SAMSUNG", "host": "192.168.1.10"}
            ]
        """.trimIndent()
        val decoded = SavedDeviceCodec.decode(mixedJson)
        assertEquals(1, decoded.size)
        assertEquals("Samsung Den", decoded[0].name)
        assertEquals(Brand.SAMSUNG, decoded[0].brand)
    }

    @Test
    fun upsertReplacesByIdAndPreservesOtherEntries() {
        val d1 = SavedDevice("wifi:SAMSUNG:1.1.1.1", "Samsung", SavedDeviceType.WIFI_TV, Brand.SAMSUNG, "1.1.1.1")
        val d2 = SavedDevice("bt:11:22:33:44:55:66", "BT TV", SavedDeviceType.BLUETOOTH_HID, btAddress = "11:22:33:44:55:66")
        val initial = listOf(d1, d2)

        val updatedD1 = d1.copy(name = "Renamed Samsung", lastUsedMs = 5000L)
        val afterUpdate = SavedDeviceCodec.upsert(initial, updatedD1)
        assertEquals(2, afterUpdate.size)
        assertEquals("Renamed Samsung", afterUpdate[0].name)
        assertEquals(d2, afterUpdate[1])

        val d3 = SavedDevice("ir:r1", "Custom Fan", SavedDeviceType.CUSTOM_IR, irRemoteId = "r1")
        val afterInsert = SavedDeviceCodec.upsert(afterUpdate, d3)
        assertEquals(3, afterInsert.size)
        assertEquals(d3, afterInsert[2])
    }

    @Test
    fun unlinkCustomIrDeviceRemovesMatchingDeviceAndClearsActiveId() {
        val wifi = SavedDevice("wifi:SAMSUNG:1.1.1.1", "Samsung", SavedDeviceType.WIFI_TV, Brand.SAMSUNG, "1.1.1.1")
        val ir1 = SavedDevice(SavedDevice.irId("r1"), "Fan", SavedDeviceType.CUSTOM_IR, irRemoteId = "r1")
        val ir2 = SavedDevice(SavedDevice.irId("r2"), "Audio", SavedDeviceType.CUSTOM_IR, irRemoteId = "r2")
        val list = listOf(wifi, ir1, ir2)

        // Removing r1 when active is r1 -> removes ir1 and clears activeSavedDeviceId
        val (after1, active1) = SavedDeviceCodec.unlinkCustomIrDevice(list, ir1.id, "r1")
        assertEquals(listOf(wifi, ir2), after1)
        assertNull(active1)

        // Removing r2 when active is wifi -> removes ir2 and preserves wifi activeId
        val (after2, active2) = SavedDeviceCodec.unlinkCustomIrDevice(after1, wifi.id, "r2")
        assertEquals(listOf(wifi), after2)
        assertEquals(wifi.id, active2)
    }
}
