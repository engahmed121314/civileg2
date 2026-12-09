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
    fun aZeroServiceMomentHasNoCrackToMeasure() {
        val r = SBCAdvancedBeam().checkCrackWidth(steel, fcPrime = 24.0, moment = 0.0)
        assertNull(r.calculatedWidth)
        assertEquals(CrackWidthNotComputedReason.ZERO_SERVICE_MOMENT, r.notComputed)
        assertFalse(r.isSafe)
    }

    @Test
    fun aProducedWidthCarriesItsOwnVerdict() {
        val r = SBCAdvancedBeam().checkCrackWidth(steel, fcPrime = 24.0, moment = 100.0)
        val width = r.calculatedWidth
        assertNotNull(width)
        assertTrue(r.isComputed)
        assertFalse(r.isIncomplete)
        assertNull(r.notComputed)
        assertTrue("the verdict follows the width", r.isSafe == (width!! <= r.allowableWidth))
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
        for ((name, result) in listOf("ECP" to ecp, "SBC" to sbc, "ACI" to aci)) {
            val crack = result.crackWidthCheck
            assertNotNull("$name must carry a crack result, not a missing card", crack)
            assertEquals(
                "$name must state why there is no width",
                CrackWidthNotComputedReason.ZERO_SERVICE_MOMENT, crack!!.notComputed
            )
            assertNull("$name must not print a width it did not compute", crack.calculatedWidth)
            assertFalse("$name must not read safe with no width", crack.isSafe)
        }
    }
}
