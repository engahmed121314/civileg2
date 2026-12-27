// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A section over the singly reinforced limit is refused, not designed as if it were singly reinforced.
 *
 * ECP 203 4-2-1-2-د asks compression steel once K passes the singly reinforced limit. This path designs singly
 * reinforced sections only, and it used to add a warning and carry on: the As that followed came from a lever arm of
 * 0.7d, a number the section cannot carry in tension steel alone. A row with no As and one reason is the honest
 * answer, and this pins it.
 *
 * The section: 300 x 400, fcu 30, fy 420, d 350. K = Mu / (fcu b d^2); at Mu = 184 kN.m that is
 * 184e6 / (30 x 300 x 350^2) = 0.1669, against the singly reinforced limit K_max = Rmax / gamma_c = 0.186 / 1.5 =
 * 0.124 at fy 420 from Table 4-1, so the demand is over it and the row must refuse.
 */
class EcpBeamCompressionSteelRefusalTest {

    private fun design(momentKnM: Double) = ECPBeam().calculateFlexureReinforcement(
        fcu = 30.0, fy = 420.0, width = 300.0, effectiveDepth = 350.0, totalDepth = 400.0,
        designMoment = momentKnM, loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun `a section over the singly reinforced limit issues no steel`() {
        val r = design(184.0)
        assertEquals("no tension steel is issued", 0.0, r.astRequired, 1e-6)
        assertEquals("and none is provided", 0.0, r.astProvided, 1e-6)
        assertEquals("no bar layout", 0, r.numberOfBars)
        assertEquals("and no bar size", 0.0, r.barDiameter, 1e-6)
        assertFalse("the row is not placeable", r.placeable)
        assertFalse("and it is not safe", r.isSafe)
    }

    @Test
    fun `the refusal names the demand, the limit and what the code asks for`() {
        val r = design(184.0)
        val why = (r.warningsEn + listOfNotNull(r.placementProblem)).joinToString(" | ")
        assertTrue("the reason says compression steel is needed: $why", why.contains("compression steel"))
        assertTrue("it names the demand: $why", why.contains("K = 0.1669"))
        assertTrue("it names the limit at this fy and fcu: $why", why.contains("K_max"))
        assertTrue("and the clause: $why", why.contains("4-2-1-2"))
        assertTrue("the Arabic twin carries the same reason: ${r.warnings}", r.warnings.any { it.contains("تسليح ضغط") })
    }

    @Test
    fun `a section under the limit is still designed`() {
        // 60 kN.m: K = 60e6/(30 x 300 x 350^2) = 0.0543, well under 0.124, so this row must still issue steel.
        val r = design(60.0)
        assertTrue("a singly reinforced section still gets steel: ${r.astRequired}", r.astRequired > 0.0)
        assertTrue("and a bar layout", r.numberOfBars > 0)
    }
}
