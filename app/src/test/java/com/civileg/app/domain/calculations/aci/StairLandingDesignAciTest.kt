// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.LandingSpanDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand calculation. Landing 1500 x 1200 mm spanning its short side, t = 150 mm, f'c = 25 MPa,
 * fy = 420 MPa, finishes 1.0 kN/m², live 4.0 kN/m², flight reaction 20 kN/m, interior cover 38 mm.
 * Ls = 1.2 m.
 * wu = 1.2 x (25 x 0.15 + 1.0) + 1.6 x 4 = 12.10 kN/m².
 * M = 12.10 x 1.44 / 8 + 20 x 1.2 / 4 = 2.178 + 6.0 = 8.178 kN.m/m.
 * V = 12.10 x 0.6 + 10 = 17.26 kN/m.
 * d = 150 - 38 - 6 = 106 mm with 12 mm bars. Flexure needs 216 mm²/m, below the Table 7.6.1.1
 * minimum 0.0018 x 1000 x 150 = 270 mm²/m, so the minimum governs the steel: 270 required against
 * 216 by flexure.
 * The selection takes the least bar that satisfies that floor at the 200 mm spacing cap, which is the
 * smallest bar the code allows in a slab: 5 Ø12 @ 200 = 5 x 113.1 = 565 mm²/m against 270 required.
 * (It used to print 5 Ø16 @ 200 = 1005, a fixed middle size that was never a requirement - the floor
 * is 270, not 1005.)
 * phi.Vc = 0.75 x 0.17 x sqrt(25) x 1000 x 106 / 1000 = 67.575 kN/m.
 */
class StairLandingDesignAciTest {
    private fun landing(reaction: Double = 20.0) = ACIStaircase().designLanding(
        spanMm = 1200.0, direction = LandingSpanDirection.SHORT_SIDE, thicknessMm = 150.0,
        fcu = 25.0, fy = 420.0, finishesKnM2 = 1.0, liveKnM2 = 4.0, flightReactionKnM = reaction
    )

    @Test fun `landing moment shear and steel match the hand calculation`() {
        val l = landing()
        assertEquals(8.178, l.momentKnM, 0.001)
        assertEquals(17.26, l.shearKn, 0.001)
        assertEquals(270.0, l.astRequired, 0.5)
        assertEquals("5 Ø12 @ 200 mm", l.bottomRebar)
        assertTrue(l.checks.all { it.isSafe })
    }

    @Test fun `the landing shear check carries the code's phi Vc`() {
        val shear = landing().checks.single { it.name.startsWith("Landing shear") }
        assertEquals(67.575, shear.limit, 0.1)
    }

    @Test fun `a larger flight reaction raises the landing moment`() {
        assertTrue(landing(40.0).momentKnM > landing(20.0).momentKnM)
    }
}
