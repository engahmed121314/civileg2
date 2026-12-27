// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.aci.ACIAdvancedBeam
import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.calculations.sbc.SBCAdvancedBeam
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.CrackWidthCheckResult
import com.civileg.app.domain.entities.CrackWidthNotComputedReason
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A crack width that was never produced is not a pass. The engines carry a stated reason and no width, and the
 * result cannot read safe without a width, so a zero can no longer stand in for "did not compute".
 */
class CrackWidthNotComputedTest {

    private val steel = ReinforcementResult(
        astRequired = 600.0, astProvided = 1200.0, barDiameter = 16.0, numberOfBars = 6,
        tiesDiameter = 8.0, tiesSpacing = 200.0, isSafe = true, utilizationRatio = 0.7
    )
    private val noSteel = steel.copy(astProvided = 0.0, numberOfBars = 0)

    @Test
    fun aResultWithNoWidthIsNotAPass() {
        val empty = CrackWidthCheckResult()
        assertNull(empty.calculatedWidth)
        assertFalse(empty.isComputed)
        assertTrue(empty.isIncomplete)
        assertFalse("a result with no width must never read safe", empty.isSafe)
    }

    @Test
    fun aStatedReasonWithAZeroWidthIsStillNotAPass() {
        // The reason and the width cannot contradict each other: "not computed" wins over a zero.
        val contradictory = CrackWidthCheckResult(
            calculatedWidth = 0.0,
            allowableWidth = 0.30,
            notComputed = CrackWidthNotComputedReason.ZERO_SERVICE_MOMENT
        )
        assertFalse(contradictory.isSafe)
    }

    @Test
    fun noProvidedSteelNamesItsReason() {
        val r = SBCAdvancedBeam().checkCrackWidth(noSteel, fcPrime = 24.0, moment = 50.0)
        assertNull(r.calculatedWidth)
        assertEquals(CrackWidthNotComputedReason.NO_PROVIDED_STEEL, r.notComputed)
        assertFalse(r.isSafe)
        assertTrue(r.clause.isNotBlank())
    }

    @Test
    fun withNoEffectiveDepthTheGuardRefusesByName() {
        // No effective depth is a real missing input: fs cannot be read from the moment without it, so it refuses
        // before anything else and says which input it is missing.
        val r = SBCAdvancedBeam().checkCrackWidth(
            steel, fcPrime = 24.0, moment = 100.0, effectiveDepth = 0.0, fy = 420.0
        )
        assertEquals(CrackWidthNotComputedReason.NO_EFFECTIVE_DEPTH, r.notComputed)
        assertNull(r.calculatedWidth)
        assertFalse(r.hasSpacing)
        assertFalse(r.isSafe)
    }

    @Test
    fun aZeroMomentTakesThePermittedTwoThirdsFyAndStillProducesASpacingCheck() {
        // SBC 304-CR-18 24.3.2.1 permits fs = (2/3)fy in place of the stress from the unfactored moment, so a zero
        // moment does not stop the check - it runs on the permission, and the result says so in words.
        val r = SBCAdvancedBeam().checkCrackWidth(
            steel, fcPrime = 24.0, moment = 0.0, effectiveDepth = 550.0, fy = 420.0
        )
        assertNull("a spacing check must not invent a width", r.calculatedWidth)
        assertTrue("the spacing check runs on the permitted stress", r.hasSpacing)
        assertNull(r.notComputed)
        // (2/3) x 420 = 280 MPa; cc = 50 mm; the lesser of 380 x (280/280) - 2.5 x 50 = 255 and 300 x 1 = 300.
        assertEquals(255.0, r.spacingMaxMm!!, 1e-6)
        // 6 bars of 16 mm in 250 mm at 50 mm cover: clear = (250 - 2 x 50 - 6 x 16) / 5 = 10.8 mm, plus one bar
        // diameter is the centre-to-centre spacing the table is read against: 26.8 mm.
        assertEquals(26.8, r.spacingProvidedMm!!, 1e-6)
        assertTrue(r.isSafe)
        assertTrue(
            "the result must present (2/3)fy as the permission it is: ${r.codeReference}",
            r.codeReference.contains("permits, not a computed stress")
        )
        assertTrue("the result names the table: ${r.clause}", r.clause.contains("24.3.2"))
    }

    @Test
    fun aSpacingLimitWithNoProvidedSpacingIsNotAComputedPass() {
        val limitOnly = CrackWidthCheckResult(spacingMaxMm = 255.0, clause = "SBC 304-CR-18 24.3.2, Table 24.3.2")
        assertFalse(limitOnly.hasSpacing)
        assertFalse(limitOnly.isComputed)
        assertTrue(limitOnly.isIncomplete)
        assertFalse("a limit with nothing measured against it is not a pass", limitOnly.isSafe)
    }

    @Test
    fun aProducedCheckCarriesItsOwnVerdict() {
        // SBC 304-CR-18 24.3.2 limits the spacing of the bonded reinforcement, not a calculated crack width, so this
        // engine now returns the spacing the section provides against the Table 24.3.2 limit. The width form this
        // test used to assert (calculatedWidth against allowableWidth) went out with the z form it was computed from.
        val r = SBCAdvancedBeam().checkCrackWidth(
            steel, fcPrime = 24.0, moment = 100.0, effectiveDepth = 550.0, fy = 420.0
        )
        assertNull("a spacing check must not invent a width", r.calculatedWidth)
        assertTrue(r.hasSpacing)
        assertTrue(r.isComputed)
        assertFalse(r.isIncomplete)
        assertNull(r.notComputed)
        assertTrue("the verdict follows the spacing", r.isSafe == (r.spacingProvidedMm!! <= r.spacingMaxMm!!))
        assertTrue("the result names the table it was read from", r.clause.contains("24.3.2"))
    }

    @Test
    fun everyAdvancedBeamEngineStatesTheZeroMomentCase() {
        val beamType = BeamType.SimplySupported(5.0)
        val ecp = ECPAdvancedBeam().designBeam(
            beamType, BeamSectionType.RECTANGULAR, 30.0, 420.0, 0.0, 0.0, 300.0, 600.0,
            inventory = null, loadCombination = LoadCombination.DEAD_LIVE
        )
        val sbc = SBCAdvancedBeam().designBeam(
            beamType, BeamSectionType.RECTANGULAR, 30.0, 420.0, 0.0, 0.0, 300.0, 600.0,
            inventory = null, loadCombination = LoadCombination.DEAD_LIVE
        )
        val aci = ACIAdvancedBeam().designBeam(
            beamType, BeamSectionType.RECTANGULAR, 30.0, 420.0, 0.0, 0.0, 300.0, 600.0,
            inventory = null, loadCombination = LoadCombination.DEAD_LIVE
        )
        // ECP still computes a width, and with no service moment it has nothing to compute it from.
        val ecpCrack = ecp.crackWidthCheck
        assertNotNull("ECP must carry a crack result, not a missing card", ecpCrack)
        assertEquals(
            "ECP must state why there is no width",
            CrackWidthNotComputedReason.ZERO_SERVICE_MOMENT, ecpCrack!!.notComputed
        )
        assertNull("ECP must not print a width it did not compute", ecpCrack.calculatedWidth)
        assertFalse("ECP must not read safe with no width", ecpCrack.isSafe)

        // SBC and ACI do not compute a width at all: they check the Table 24.3.2 spacing. With no service moment
        // 24.3.2.1 permits fs = (2/3)fy, so the check runs on that permission and says so - it is not a stress the
        // section computed, and the engine labels it as the permission.
        for ((name, result) in listOf("SBC" to sbc, "ACI" to aci)) {
            val crack = result.crackWidthCheck
            assertNotNull("$name must carry a spacing result, not a missing card", crack)
            assertNull("$name must not print a width it did not compute", crack!!.calculatedWidth)
            assertTrue("$name checks the Table 24.3.2 spacing", crack.hasSpacing)
            assertTrue("$name must name the table", crack.clause.contains("24.3.2"))
            assertTrue(
                "$name must label (2/3)fy as the permission it is, not as a computed stress",
                crack.codeReference.contains("permits, not a computed stress")
            )
        }
    }
}
