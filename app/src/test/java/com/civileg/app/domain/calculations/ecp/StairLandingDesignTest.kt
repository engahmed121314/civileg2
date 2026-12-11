package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand calculation, landing 1500 x 1200 mm, t = 150, fcu 25, fy 360, finishes 1.0, live 4.0, flight reaction 20 kN/m.
 * Ls = 1.2 m. wu = 1.4 x (25 x 0.15 + 1.0) + 1.6 x 4 = 13.05 kN/m2.
 * M = 13.05 x 1.44 / 8 + 20 x 1.2 / 4 = 8.349 kN.m/m. V = 13.05 x 0.6 + 10 = 17.83 kN/m.
 * d = 150 - 25 - 6 = 119. K = 8.349e6 / (25 x 1000 x 119^2) = 0.02358. z = 115.77. As = 8.349e6 / (313.04 x 115.77) = 230.4 mm2/m.
 * The 6-2-1-2-3 minimum is 0.6/360 = 0.0016667 of Ac = 1000 x 150 = 250.0 mm2/m, which governs over the 230.4 flexure
 * demand. On b x d it was 198.3, under the demand, so the minimum never showed here until the basis was corrected.
 * Concrete shear 0.16 x sqrt(25/1.5) x 119 = 77.7 kN/m.
 */
class StairLandingDesignTest {
    private fun landing(reaction: Double = 20.0) = ECPStaircase().designLanding(
        lengthMm = 1500.0, widthMm = 1200.0, thicknessMm = 150.0, fcu = 25.0, fy = 360.0,
        finishesKnM2 = 1.0, liveKnM2 = 4.0, flightReactionKnM = reaction
    )

    @Test fun `landing moment shear and steel match the hand calculation`() {
        val l = landing()
        assertEquals(8.349, l.momentKnM, 0.001)
        assertEquals(17.83, l.shearKn, 0.001)
        assertEquals(250.0, l.astRequired, 0.2)
        assertTrue(l.checks.all { it.isSafe })
    }

    @Test fun `a larger flight reaction raises the landing moment`() {
        assertTrue(landing(40.0).momentKnM > landing(20.0).momentKnM)
    }

    @Test fun `an overloaded thin landing fails its check instead of passing`() {
        val l = ECPStaircase().designLanding(
            lengthMm = 3000.0, widthMm = 3000.0, thicknessMm = 100.0, fcu = 25.0, fy = 360.0,
            finishesKnM2 = 1.0, liveKnM2 = 5.0, flightReactionKnM = 80.0
        )
        assertTrue(l.checks.any { !it.isSafe })
    }
}
