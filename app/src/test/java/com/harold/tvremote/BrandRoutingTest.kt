package com.harold.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandRoutingTest {

    @Test
    fun allBrandsHaveExpectedProtocolWifiSupportIrBrandIdAndLabel() {
        val expected = mapOf(
            Brand.SAMSUNG to Triple(BrandProtocol.SAMSUNG_TIZEN, true, "samsung" to "Samsung"),
            Brand.TCL_GOOGLE_TV to Triple(BrandProtocol.ANDROID_TV_V2, true, "tcl" to "TCL Google TV"),
            Brand.COOCAA to Triple(BrandProtocol.ANDROID_TV_V2, true, "coocaa" to "Coocaa"),
            Brand.DEVANT to Triple(BrandProtocol.ANDROID_TV_V2, true, "devant" to "Devant / Skyworth"),
            Brand.PHILIPS to Triple(BrandProtocol.ANDROID_TV_V2, true, "philips" to "Philips"),
            Brand.SONY to Triple(BrandProtocol.ANDROID_TV_V2, true, "sony" to "Sony"),
            Brand.GENERIC_ANDROID_TV to Triple(BrandProtocol.ANDROID_TV_V2, true, "generic" to "Android / Google TV"),
            Brand.ASTRON to Triple(BrandProtocol.IR_ONLY, false, "astron" to "Astron (IR / Legacy)")
        )

        assertEquals(expected.keys, Brand.values().toSet())

        Brand.values().forEach { brand ->
            val (protocol, supportsWifi, idAndLabel) = expected.getValue(brand)
            val (irBrandId, label) = idAndLabel
            assertEquals("protocol for ${brand.name}", protocol, brand.protocol)
            assertEquals("supportsWifi for ${brand.name}", supportsWifi, brand.supportsWifi)
            assertEquals("irBrandId for ${brand.name}", irBrandId, brand.irBrandId)
            assertEquals("label for ${brand.name}", label, brand.label)
            assertTrue("pairingHint non-blank for ${brand.name}", brand.pairingHint.isNotBlank())
        }
    }

    @Test
    fun brandRegistryListsAllAndWifiSupportedBrands() {
        val all = BrandRegistry.allBrands()
        assertEquals(Brand.values().toList(), all)
        assertEquals(8, all.size)

        val wifi = BrandRegistry.wifiSupportedBrands()
        assertEquals(
            listOf(
                Brand.SAMSUNG,
                Brand.TCL_GOOGLE_TV,
                Brand.COOCAA,
                Brand.DEVANT,
                Brand.PHILIPS,
                Brand.SONY,
                Brand.GENERIC_ANDROID_TV
            ),
            wifi
        )
        assertFalse(wifi.contains(Brand.ASTRON))
        assertTrue(wifi.all { it.supportsWifi })
    }

    @Test
    fun controllerForRoutesByProtocolAndPreservesTclAliasCompatibility() {
        val samsung = BrandRegistry.controllerFor(Brand.SAMSUNG, "127.0.0.1", null)
        assertTrue(samsung is SamsungTvClient)

        val androidTvBrands = listOf(
            Brand.TCL_GOOGLE_TV,
            Brand.COOCAA,
            Brand.DEVANT,
            Brand.PHILIPS,
            Brand.SONY,
            Brand.GENERIC_ANDROID_TV
        )
        androidTvBrands.forEach { brand ->
            val controller = BrandRegistry.controllerFor(brand, "127.0.0.1", null)
            assertTrue("Expected GoogleTvClient for ${brand.name}", controller is GoogleTvClient)
            assertTrue("Expected TclGoogleTvClient compatibility for ${brand.name}", controller is TclGoogleTvClient)
        }

        val legacyAlias: TclGoogleTvClient = GoogleTvClient("127.0.0.1", null)
        assertTrue(legacyAlias is GoogleTvClient)

        assertNull(BrandRegistry.controllerFor(Brand.ASTRON, "127.0.0.1", null))
    }

    @Test
    fun serviceTypeForAndTvScannerServiceTypeMatchProtocol() {
        assertEquals("_samsungmsf._tcp.", BrandRegistry.serviceTypeFor(Brand.SAMSUNG))
        assertEquals("_samsungmsf._tcp.", TvScanner.serviceType(Brand.SAMSUNG))

        val androidTvBrands = listOf(
            Brand.TCL_GOOGLE_TV,
            Brand.COOCAA,
            Brand.DEVANT,
            Brand.PHILIPS,
            Brand.SONY,
            Brand.GENERIC_ANDROID_TV
        )
        androidTvBrands.forEach { brand ->
            assertEquals(GoogleTvProtocol.SERVICE_TYPE, BrandRegistry.serviceTypeFor(brand))
            assertEquals(GoogleTvProtocol.SERVICE_TYPE, TvScanner.serviceType(brand))
            assertEquals("_androidtvremote2._tcp.", TvScanner.serviceType(brand))
        }

        assertNull(BrandRegistry.serviceTypeFor(Brand.ASTRON))
        assertNull(TvScanner.serviceType(Brand.ASTRON))
    }

    @Test
    fun defaultAppsMatchSamsungAndroidTvAndIrOnlyBrands() {
        assertEquals(
            listOf(
                TvApp("YouTube", "111299001912"),
                TvApp("Netflix", "3201907018807")
            ),
            AppStore.defaultApps(Brand.SAMSUNG)
        )

        val expectedAndroidApps = listOf(
            TvApp("YouTube", "com.google.android.youtube.tv"),
            TvApp("Netflix", "com.netflix.ninja")
        )
        listOf(
            Brand.TCL_GOOGLE_TV,
            Brand.COOCAA,
            Brand.DEVANT,
            Brand.PHILIPS,
            Brand.SONY,
            Brand.GENERIC_ANDROID_TV
        ).forEach { brand ->
            assertEquals("defaultApps for ${brand.name}", expectedAndroidApps, AppStore.defaultApps(brand))
        }

        assertEquals(emptyList<TvApp>(), AppStore.defaultApps(Brand.ASTRON))
    }

    @Test
    fun resolveConnectionModeMigratesLegacyAndHandlesInvalidValues() {
        assertEquals(ConnectionMode.WIFI, AppStore.resolveConnectionMode("WIFI", legacyBtMode = false))
        assertEquals(ConnectionMode.WIFI, AppStore.resolveConnectionMode("WIFI", legacyBtMode = true))
        assertEquals(ConnectionMode.BLUETOOTH, AppStore.resolveConnectionMode("BLUETOOTH", legacyBtMode = false))
        assertEquals(ConnectionMode.BLUETOOTH, AppStore.resolveConnectionMode("BLUETOOTH", legacyBtMode = true))
        assertEquals(ConnectionMode.IR, AppStore.resolveConnectionMode("IR", legacyBtMode = false))
        assertEquals(ConnectionMode.IR, AppStore.resolveConnectionMode("IR", legacyBtMode = true))

        assertEquals(ConnectionMode.BLUETOOTH, AppStore.resolveConnectionMode(null, legacyBtMode = true))
        assertEquals(ConnectionMode.WIFI, AppStore.resolveConnectionMode(null, legacyBtMode = false))

        assertEquals(ConnectionMode.WIFI, AppStore.resolveConnectionMode("UNKNOWN_MODE", legacyBtMode = false))
        assertEquals(ConnectionMode.BLUETOOTH, AppStore.resolveConnectionMode("UNKNOWN_MODE", legacyBtMode = true))
        assertEquals(ConnectionMode.WIFI, AppStore.resolveConnectionMode("", legacyBtMode = false))
    }
}
