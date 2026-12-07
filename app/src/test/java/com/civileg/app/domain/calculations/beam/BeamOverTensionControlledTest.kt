package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A section whose required steel is past the tension-controlled limit cannot be designed as singly reinforced, so
 * no bar layout is offered. 250 x 300, d 250, fcu 25, fy 420: at 100 kN.m the required rho is 0.0241 against a
 * limit of 0.0129, and the layout the search used to return was 5 dia 25 with a compression block of 242 mm,
 * deeper than the effective depth of 230 mm.
 */
class BeamOverTensionControlledTest {

    @Test fun sbcSectionOverTheLimitGivesNoBarLayout() {
        val r = SBCBeam().calculateFlexureReinforcement(25.0, 420.0, 250.0, 250.0, 300.0, 100.0, LoadCombination.DEAD_LIVE)
        assertEquals(0, r.numberOfBars)
        assertEquals(0.0, r.astProvided, 1e-9)
        assertEquals(0.0, r.barDiameter, 1e-9)
        assertEquals(0.0, r.neutralAxisDepth, 1e-9)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("needs compression steel or a larger section") })
    }

    @Test fun aciSectionOverTheLimitGivesNoBarLayout() {
        val r = ACIBeam().calculateFlexureReinforcement(25.0, 420.0, 250.0, 250.0, 300.0, 100.0, LoadCombination.DEAD_LIVE)
        assertEquals(0, r.numberOfBars)
        assertEquals(0.0, r.astProvided, 1e-9)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("needs compression steel or a larger section") })
    }

    @Test fun sbcSectionUnderTheLimitStillGetsItsLayout() {
        // 5 dia 16 = 5 x pi x 8^2 = 1005.3 mm2, worked by hand, and this is the same layout master returns.
        val r = SBCBeam().calculateFlexureReinforcement(25.0, 420.0, 250.0, 250.0, 300.0, 60.0, LoadCombination.DEAD_LIVE)
        assertEquals(5, r.numberOfBars)
        assertEquals(16.0, r.barDiameter, 1e-9)
        assertEquals(1005.3, r.astProvided, 0.1)
        assertTrue(r.isSafe)
        assertFalse(r.warnings.any { it.contains("needs compression steel") })
    }

    @Test fun aciSectionUnderTheLimitStillGetsItsLayout() {
        val r = ACIBeam().calculateFlexureReinforcement(25.0, 420.0, 250.0, 250.0, 300.0, 60.0, LoadCombination.DEAD_LIVE)
        assertTrue(r.numberOfBars > 0)
        assertTrue(r.astProvided > 0.0)
        assertFalse(r.warnings.any { it.contains("needs compression steel") })
    }
}
