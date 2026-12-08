package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.calculations.sbc.SBCAdvancedBeam
import com.civileg.app.domain.entities.AdvancedBeamResult
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.crackCheckIncomplete
import com.civileg.app.domain.entities.passesAllChecks
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A crack width the engine computed and failed must stop the page reading as passing, and a crack
 * width that was never computed must not read as a pass either. The card's banner used to AND flexure,
 * shear and deflection only, so both cases printed "the checks run passed" - on a 250x600 beam over a
 * 6 m span the ECP crack width was 0.320 mm against a 0.300 mm limit and the banner was still safe.
 * That beam's width is 0.278 mm once the lever arm comes from the section instead of from the bar
 * diameter, so the section the ECP case below uses is a 300x700 over 6 m: flexure, shear and
 * deflection all pass on it and the crack width is over the limit.
 */
class BeamCrackVerdictTest {

    private fun ecp(): AdvancedBeamResult = ECPAdvancedBeam().designBeam(
        beamType = BeamType.SimplySupported(6.0),
        sectionType = BeamSectionType.RECTANGULAR,
        fcu = 35.0,
        fy = 400.0,
        deadLoad = 30.0,
        liveLoad = 20.0,
        width = 300.0,
        depth = 700.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun sbc(): AdvancedBeamResult = SBCAdvancedBeam().designBeam(
        beamType = BeamType.SimplySupported(6.0),
        sectionType = BeamSectionType.RECTANGULAR,
        fcu = 30.0,
        fy = 400.0,
        deadLoad = 25.0,
        liveLoad = 15.0,
        width = 250.0,
        depth = 600.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun assertCrackStopsTheVerdict(engine: String, r: AdvancedBeamResult) {
        val cw = r.crackWidthCheck
        assertNotNull("$engine: the crack width check must run for a section with a bar layout", cw)
        assertFalse(
            "$engine: premise - this section's crack width is over the limit, " +
                "was ${cw!!.calculatedWidth} mm against ${cw.allowableWidth} mm",
            cw.isSafe
        )
        assertTrue(
            "$engine: premise - flexure, shear and deflection pass, so only the crack check can stop the verdict",
            r.flexureResult.isSafe && r.shearResult.isSafe && r.deflectionCheck.isSafe
        )
        assertFalse("$engine: a design whose crack width exceeds the limit must not pass", r.passesAllChecks)
    }

    @Test
    fun aComputedAndFailedCrackWidthStopsTheVerdict_ecp() {
        assertCrackStopsTheVerdict("ECP", ecp())
    }

    @Test
    fun aComputedAndFailedCrackWidthStopsTheVerdict_sbc() {
        assertCrackStopsTheVerdict("SBC", sbc())
    }

    @Test
    fun aCrackWidthThatWasNotComputedIsNotAPass() {
        val r = ecp().copy(crackWidthCheck = null)
        assertTrue("the page must know the check did not run", r.crackCheckIncomplete)
        assertFalse("a check that did not run must not read as a check that passed", r.passesAllChecks)
    }

    @Test
    fun theVerdictCanPassSoItIsNotAConstantFalse() {
        val r = sbc()
        val passing = r.copy(crackWidthCheck = r.crackWidthCheck!!.copy(isSafe = true))
        assertTrue(
            "with flexure, shear, deflection and crack width all passing the verdict must pass",
            passing.passesAllChecks
        )
        assertFalse("and it must not claim the check is missing when it ran", passing.crackCheckIncomplete)
    }
}
