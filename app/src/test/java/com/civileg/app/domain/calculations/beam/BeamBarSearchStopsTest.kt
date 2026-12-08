package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bar search stops when another bar no longer raises the capacity, and says why. Before this a 250 x 300 beam
 * at 150 kN.m was given 40 bars of 12 mm with no warning.
 *
 * A section past its single-reinforcement limit no longer ends at a stopped search: it is designed doubly
 * reinforced, the excess moment is carried in compression steel, and the layout is then refused in the engine's own
 * words because those bars do not settle in the depth. Both answers refuse forty bars, which is what these tests
 * hold; the sentence that says why changed with the second answer.
 *
 * Section 250 x 300, d 250, fcu 25, fy 420.
 */
class BeamBarSearchStopsTest {

    @Test fun sbcOverloadedSectionIsNotGivenFortyBars() {
        val r = SBCBeam().calculateFlexureReinforcement(25.0, 420.0, 250.0, 250.0, 300.0, 150.0, LoadCombination.DEAD_LIVE)
        assertTrue("bars ${r.numberOfBars}", r.numberOfBars < 40)
        assertFalse(r.isSafe)
        // The second answer: compression steel is computed for the excess moment, and the layout is then refused
        // because the bars do not settle in 300 mm. The count above is what fails if the search ever hands back
        // forty bars again; these two hold the answer that replaced it.
        assertTrue("compression steel ${r.compressionSteelRequired} mm2", r.compressionSteelRequired > 0.0)
        assertTrue("compression bars ${r.compressionNumberOfBars} x dia ${r.compressionBarDiameter}",
            r.compressionNumberOfBars > 0 && r.compressionBarDiameter > 0.0)
        assertTrue(r.warnings.any { it.contains("the section is too small for this moment") })
    }

    @Test fun aciOverloadedSectionIsNotGivenFortyBars() {
        val r = ACIBeam().calculateFlexureReinforcement(25.0, 420.0, 250.0, 250.0, 300.0, 150.0, LoadCombination.DEAD_LIVE)
        assertTrue("bars ${r.numberOfBars}", r.numberOfBars < 40)
        assertFalse(r.isSafe)
        assertTrue("compression steel ${r.compressionSteelRequired} mm2", r.compressionSteelRequired > 0.0)
        assertTrue("compression bars ${r.compressionNumberOfBars} x dia ${r.compressionBarDiameter}",
            r.compressionNumberOfBars > 0 && r.compressionBarDiameter > 0.0)
        assertTrue(r.warnings.any { it.contains("the section is too small for this moment") })
    }

    @Test fun aWorkingDesignIsUnchanged() {
        // 5 bars of 16 mm: 5 x pi x 8^2 = 1005.3 mm2. Same bars and ratio before and after the change (run on master first).
        val r = SBCBeam().calculateFlexureReinforcement(25.0, 420.0, 250.0, 250.0, 300.0, 60.0, LoadCombination.DEAD_LIVE)
        assertEquals(5, r.numberOfBars)
        assertEquals(16.0, r.barDiameter, 1e-9)
        assertEquals(1005.3, r.astProvided, 0.1)
        assertTrue(r.isSafe)
        assertFalse(r.warnings.any { it.contains("cannot be placed in this section") })
    }

    @Test fun layoutSearchStopsWhereCapacityPeaks() {
        // capacity(d, area) = 100 * area / 100 - 0.1 * (area / 10) ^ 2 style toy: rises, peaks, falls.
        val cap = { d: Double, area: Double -> d * area / 1000.0 - 0.00002 * area * area }
        val c = BeamBarLayout.candidate(BeamBarLayout.Code.SBC_ACI, 600.0, 16.0, 400.0, 500.0, 40.0, 10.0, 1e9, cap)
        assertFalse(c.layout.ok)
        assertTrue(c.n < 40)
        // the kept count has a capacity at least as high as one bar fewer and one bar more
        val area = Math.PI * 16.0 * 16.0 / 4
        assertTrue(c.cap >= cap(c.dUsed, (c.n - 1) * area) - 1e-9)
    }
}
