package com.harold.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IrSetupFlowTest {

    @Test
    fun initialStateAndEmptyTemplateGuardsBehaveSafely() {
        val initial = IrSetupUiState()
        assertEquals(IrSetupStep.CATEGORY, initial.step)
        assertEquals(ApplianceCategory.TV, initial.category)
        assertEquals("", initial.brandSearch)
        assertNull(initial.selectedBrandGroup)
        assertEquals(0, initial.templateIndex)
        assertTrue(initial.templates.isEmpty())
        assertNull(IrSetupReducer.currentTemplate(initial))
        assertEquals("No templates available", IrSetupReducer.progressLabel(initial))

        // Stepping with empty templates must be a safe no-op
        assertEquals(initial, IrSetupReducer.stepTemplate(initial, 1))
        assertEquals(initial, IrSetupReducer.stepTemplate(initial, -1))

        // Unknown brand yields empty templates and safe guards
        val unknownBrand = IrSetupReducer.selectBrand(
            IrSetupReducer.selectCategory(initial, ApplianceCategory.TV),
            "NonExistentBrandXYZ"
        )
        assertEquals(IrSetupStep.TEST_TEMPLATE, unknownBrand.step)
        assertTrue(unknownBrand.templates.isEmpty())
        assertNull(IrSetupReducer.currentTemplate(unknownBrand))
        assertEquals("No templates available", IrSetupReducer.progressLabel(unknownBrand))
        assertEquals(unknownBrand, IrSetupReducer.stepTemplate(unknownBrand, 1))
    }

    @Test
    fun categoryBrandSearchAndBackNavigationTransitionsWorkAcrossAllCategories() {
        val start = IrSetupUiState()
        assertNull(IrSetupReducer.goBack(start))

        ApplianceCategory.values().forEach { category ->
            val brandStep = IrSetupReducer.selectCategory(
                start.copy(brandSearch = "stale query"),
                category
            )
            assertEquals(IrSetupStep.BRAND, brandStep.step)
            assertEquals(category, brandStep.category)
            assertEquals("", brandStep.brandSearch)

            val expectedGroups = IrDatabase.brandGroupsFor(category)
            assertTrue("Expected brand groups for ${category.name}", expectedGroups.isNotEmpty())
            assertEquals(expectedGroups, IrSetupReducer.filteredBrands(brandStep))

            val firstGroupName = expectedGroups.first().first
            val queryToken = firstGroupName.take(3).lowercase()
            val searched = IrSetupReducer.updateBrandSearch(brandStep, queryToken)
            val filtered = IrSetupReducer.filteredBrands(searched)
            assertTrue(filtered.any { it.first == firstGroupName })
            assertTrue(filtered.all { it.first.contains(queryToken, ignoreCase = true) })

            val noMatch = IrSetupReducer.filteredBrands(
                IrSetupReducer.updateBrandSearch(brandStep, "zzzz_no_such_brand_999")
            )
            assertTrue(noMatch.isEmpty())

            val testStep = IrSetupReducer.selectBrand(searched, firstGroupName)
            assertEquals(IrSetupStep.TEST_TEMPLATE, testStep.step)
            assertEquals(firstGroupName, testStep.selectedBrandGroup)
            assertEquals(0, testStep.templateIndex)
            assertEquals(expectedGroups.first().second, testStep.templates)
            assertEquals(expectedGroups.first().second.first(), IrSetupReducer.currentTemplate(testStep))
            assertEquals("Template 1 / ${testStep.templates.size}", IrSetupReducer.progressLabel(testStep))

            val backToBrand = IrSetupReducer.goBack(testStep)
            assertNotNull(backToBrand)
            assertEquals(IrSetupStep.BRAND, backToBrand!!.step)
            assertEquals(category, backToBrand.category)

            val backToCategory = IrSetupReducer.goBack(backToBrand)
            assertNotNull(backToCategory)
            assertEquals(IrSetupStep.CATEGORY, backToCategory!!.step)
            assertNull(IrSetupReducer.goBack(backToCategory))
        }
    }

    @Test
    fun tclTemplateSteppingWrapsAroundCleanlyAcrossAllTclTemplates() {
        val step1 = IrSetupReducer.selectCategory(IrSetupUiState(), ApplianceCategory.TV)
        val tclFiltered = IrSetupReducer.filteredBrands(IrSetupReducer.updateBrandSearch(step1, "tcl"))
        val tclGroup = tclFiltered.firstOrNull { it.first == "TCL" }
        assertNotNull("Expected TCL brand group in TV category", tclGroup)
        assertTrue("Expected >= 24 TCL templates", tclGroup!!.second.size >= 24)

        var state = IrSetupReducer.selectBrand(step1, "TCL")
        val total = state.templates.size
        assertEquals("Template 1 / $total", IrSetupReducer.progressLabel(state))
        assertEquals(state.templates.first(), IrSetupReducer.currentTemplate(state))

        // Wrap backward from 0 -> total - 1
        val wrappedBack = IrSetupReducer.stepTemplate(state, -1)
        assertEquals(total - 1, wrappedBack.templateIndex)
        assertEquals("Template $total / $total", IrSetupReducer.progressLabel(wrappedBack))
        assertEquals(state.templates.last(), IrSetupReducer.currentTemplate(wrappedBack))

        // Wrap forward from total - 1 -> 0
        val wrappedFwd = IrSetupReducer.stepTemplate(wrappedBack, 1)
        assertEquals(0, wrappedFwd.templateIndex)
        assertEquals("Template 1 / $total", IrSetupReducer.progressLabel(wrappedFwd))

        // Large negative and positive deltas wrap safely
        val largeNeg = IrSetupReducer.stepTemplate(state, -(total * 3 + 2))
        assertEquals(total - 2, largeNeg.templateIndex)
        val largePos = IrSetupReducer.stepTemplate(state, total * 2 + 5)
        assertEquals(5, largePos.templateIndex)

        // Step sequentially through every TCL template
        val seenIds = mutableSetOf<String>()
        for (i in 0 until total) {
            val current = IrSetupReducer.currentTemplate(state)!!
            seenIds.add(current.id)
            assertEquals("Template ${i + 1} / $total", IrSetupReducer.progressLabel(state))
            state = IrSetupReducer.stepTemplate(state, 1)
        }
        assertEquals(total, seenIds.size)
        assertEquals(0, state.templateIndex)
    }

    @Test
    fun testActionsAndEncodingWorkForAllCategoriesIncludingStatefulAc() {
        val tv = IrDatabase.findProfile("tv_tcl")!!
        val tvActions = IrSetupHelpers.testActionsFor(ApplianceCategory.TV)
        assertEquals(
            listOf(IrAction.POWER, IrAction.VOL_UP, IrAction.VOL_DOWN, IrAction.MUTE, IrAction.OK, IrAction.BACK, IrAction.HOME),
            tvActions
        )
        tvActions.forEach { action ->
            val sig = IrSetupHelpers.encodeTestAction(tv, action)
            assertNotNull("Expected TV signal for ${action.name}", sig)
            assertTrue(sig!!.frequencyHz in 20_000..60_000)
            assertTrue(sig.pattern.isNotEmpty())
        }

        val ac = IrDatabase.findProfile("ac_carrier")!!
        assertTrue(ac.usesStatefulAc)
        val acActions = IrSetupHelpers.testActionsFor(ApplianceCategory.AIR_CONDITIONER)
        assertEquals(listOf(IrAction.AC_POWER_TOGGLE, IrAction.AC_TEMP_UP, IrAction.AC_SWING), acActions)
        val acPowerSig = IrSetupHelpers.encodeTestAction(ac, IrAction.AC_POWER_TOGGLE)!!
        val acTempUpSig = IrSetupHelpers.encodeTestAction(ac, IrAction.AC_TEMP_UP)!!
        val acSwingSig = IrSetupHelpers.encodeTestAction(ac, IrAction.AC_SWING)!!
        assertNotEquals(acPowerSig, acTempUpSig)
        assertTrue(acSwingSig.pattern.isNotEmpty())

        val fan = IrDatabase.findProfile("fan_asahi")!!
        val fanActions = IrSetupHelpers.testActionsFor(ApplianceCategory.FAN)
        assertEquals(listOf(IrAction.FAN_POWER, IrAction.FAN_SPEED, IrAction.FAN_OSCILLATE), fanActions)
        fanActions.forEach { action ->
            assertNotNull(IrSetupHelpers.encodeTestAction(fan, action))
        }

        val audio = IrDatabase.findProfile("audio_samsung")!!
        val audioActions = IrSetupHelpers.testActionsFor(ApplianceCategory.AUDIO)
        assertEquals(listOf(IrAction.POWER, IrAction.VOL_UP, IrAction.VOL_DOWN, IrAction.MUTE), audioActions)
        audioActions.forEach { action ->
            assertNotNull(IrSetupHelpers.encodeTestAction(audio, action))
        }

        val stb = IrDatabase.findProfile("stb_cignal")!!
        val stbActions = IrSetupHelpers.testActionsFor(ApplianceCategory.SET_TOP_BOX)
        assertTrue(stbActions.containsAll(listOf(IrAction.POWER, IrAction.VOL_UP, IrAction.OK, IrAction.BACK)))
        assertNotNull(IrSetupHelpers.encodeTestAction(stb, IrAction.POWER))
    }

    @Test
    fun buildCustomIrRemoteForProfileMaterializesStatefulAcAndStandardProfiles() {
        val ac = IrDatabase.findProfile("ac_carrier")!!
        val acRemote = IrSetupHelpers.buildCustomIrRemoteForProfile(ac, "Bedroom AC")
        assertEquals("preset_ac_carrier", acRemote.id)
        assertEquals("Bedroom AC", acRemote.name)
        assertEquals(ApplianceCategory.AIR_CONDITIONER.label, acRemote.applianceType)
        val labels = acRemote.buttons.map { it.label }
        assertTrue(labels.containsAll(listOf("Power On", "Power Off", "Cool 22°C", "Cool 24°C", "Cool 26°C", "Swing", "Timer")))
        assertEquals(CustomIrButtonRole.POWER, acRemote.buttons.first { it.label == "Power On" }.role)
        assertEquals(CustomIrButtonRole.POWER, acRemote.buttons.first { it.label == "Power Off" }.role)
        acRemote.buttons.forEach { btn ->
            assertTrue(btn.frequencyHz in 20_000..60_000)
            assertTrue(btn.pattern.isNotEmpty())
            assertTrue(btn.pattern.all { it > 0 })
        }

        val tv = IrDatabase.findProfile("tv_tcl")!!
        val tvRemote = IrSetupHelpers.buildCustomIrRemoteForProfile(tv)
        assertEquals("preset_tv_tcl", tvRemote.id)
        assertEquals(tv.brand, tvRemote.name)
        assertEquals(ApplianceCategory.TV.label, tvRemote.applianceType)
        assertEquals(tv.actions.size, tvRemote.buttons.size)
        assertEquals(CustomIrButtonRole.POWER, tvRemote.buttons.first { it.label == "Power" }.role)
    }
}
