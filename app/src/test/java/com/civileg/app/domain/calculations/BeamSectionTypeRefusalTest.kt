// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedBeam
import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.calculations.sbc.SBCAdvancedBeam
import com.civileg.app.domain.entities.AdvancedBeamResult
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The three advanced beam engines take a section type. Each designs one shape, so every other value is
 * refused by name instead of being echoed into the result: today the page passes RECTANGULAR, and the
 * first caller that passes T_SECTION has to get a refusal rather than a rectangular design stamped
 * T-Section. RECTANGULAR is asserted in the same test because three screens pass it on every beam they
 * design, so a mistake in that direction would take the beam page out.
 */
class BeamSectionTypeRefusalTest {

    private val beamType = BeamType.SimplySupported(6.0)

    private fun ecp(type: BeamSectionType): AdvancedBeamResult = ECPAdvancedBeam().designBeam(
        beamType = beamType,
        sectionType = type,
        fcu = 30.0,
        fy = 400.0,
        deadLoad = 25.0,
        liveLoad = 15.0,
        width = 250.0,
        depth = 600.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun sbc(type: BeamSectionType): AdvancedBeamResult = SBCAdvancedBeam().designBeam(
        beamType = beamType,
        sectionType = type,
        fcu = 30.0,
        fy = 400.0,
        deadLoad = 25.0,
        liveLoad = 15.0,
        width = 250.0,
        depth = 600.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun aci(type: BeamSectionType): AdvancedBeamResult = ACIAdvancedBeam().designBeam(
        beamType = beamType,
        sectionType = type,
        fcu = 30.0,
        fy = 420.0,
        deadLoad = 25.0,
        liveLoad = 15.0,
        width = 250.0,
        depth = 600.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun assertRefused(
        engine: String,
        type: BeamSectionType,
        design: (BeamSectionType) -> AdvancedBeamResult
    ) {
        try {
            val result = design(type)
            fail("$engine designed a ${type.displayName}: it returns a ${result.sectionType.displayName} design and must refuse instead")
        } catch (e: IllegalArgumentException) {
            val message = e.message
            assertNotNull("$engine refused ${type.displayName} with no message", message)
            assertTrue(
                "$engine: the refusal must name ${type.displayName}, was: $message",
                message!!.contains(type.displayName)
            )
            assertTrue(
                "$engine: the refusal must say the app does not design it, was: $message",
                message.contains("does not design")
            )
        }
    }

    @Test
    fun ecpRefusesTAndL() {
        assertRefused("ECP", BeamSectionType.T_SECTION, ::ecp)
        assertRefused("ECP", BeamSectionType.L_SECTION, ::ecp)
    }

    @Test
    fun sbcRefusesTAndL() {
        assertRefused("SBC", BeamSectionType.T_SECTION, ::sbc)
        assertRefused("SBC", BeamSectionType.L_SECTION, ::sbc)
    }

    @Test
    fun aciRefusesTAndL() {
        assertRefused("ACI", BeamSectionType.T_SECTION, ::aci)
        assertRefused("ACI", BeamSectionType.L_SECTION, ::aci)
    }

    @Test
    fun rectangularStillDesignsOnAllThreeCodes() {
        listOf<Pair<String, (BeamSectionType) -> AdvancedBeamResult>>(
            "ECP" to ::ecp,
            "SBC" to ::sbc,
            "ACI" to ::aci
        ).forEach { (engine, design) ->
            val result = design(BeamSectionType.RECTANGULAR)
            assertEquals("$engine: the result must say RECTANGULAR", BeamSectionType.RECTANGULAR, result.sectionType)
            assertTrue("$engine: a rectangular beam must still produce steel", result.flexureResult.astRequired > 0.0)
        }
    }
}
