package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A spacing the shear design did not produce is not the design's spacing.
 *
 * Where the shear demand does not reach half the concrete capacity, none of the three beam engines sizes a stirrup
 * and each publishes the code's maximum spacing instead - 200 mm on ECP, 600 mm on ACI, the table value on SBC.
 * That number used to reach the sheet, the card and the schedule as a designed pitch. It now carries the state that
 * says what it is, so the sheet can print the maximum as a maximum.
 *
 * The demand here is 5 kN on a 300 x 600 beam, far below half the concrete capacity of any of the three codes, and
 * 150 kN on the same section is well above it, so the two branches are both exercised.
 */
class StirrupSpacingWithoutDesignTest {

    private fun ecp(vu: Double) = ECPBeam().calculateShearReinforcement(
        fcu = 30.0, fy = 420.0, width = 300.0, effectiveDepth = 550.0,
        designShear = vu, axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE,
        totalDepthMm = 600.0
    )

    @Test
    fun ecpSaysTheSpacingIsTheMaximumWhenNoLinksAreRequired() {
        val r = ecp(5.0)
        assertFalse("no links were sized, so the spacing is not a design result", r.stirrupsRequired)
        assertEquals("the published spacing is the ECP maximum", 200.0, r.stirrupSpacing, 1e-9)
    }

    @Test
    fun ecpSaysTheSpacingIsDesignedWhenLinksAreRequired() {
        assertTrue("150 kN on a 300 x 600 section is above half the concrete capacity", ecp(150.0).stirrupsRequired)
    }

    @Test
    fun aciSaysTheSpacingIsTheMaximumWhenNoLinksAreRequired() {
        val r = ACIBeam().calculateShearReinforcement(
            fcu = 30.0, fy = 420.0, width = 300.0, effectiveDepth = 550.0,
            designShear = 5.0, axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertFalse("no links were sized, so the spacing is not a design result", r.stirrupsRequired)
        assertEquals("the published spacing is the ACI maximum", 600.0, r.stirrupSpacing, 1e-9)
    }

    @Test
    fun sbcSaysTheSpacingIsTheMaximumWhenNoLinksAreRequired() {
        val r = SBCBeam().calculateShearReinforcement(
            fcu = 30.0, fy = 420.0, width = 300.0, effectiveDepth = 550.0,
            designShear = 5.0, axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE,
            grossAreaMm2 = 300.0 * 600.0, smallestFlexuralBarDiaMm = 16.0
        )
        assertFalse("no links were sized, so the spacing is not a design result", r.stirrupsRequired)
    }
}
