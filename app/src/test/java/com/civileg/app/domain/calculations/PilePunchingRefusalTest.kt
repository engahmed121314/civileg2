// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.PileCapInput
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A pile whose critical section leaves the cap has no closed perimeter, so the punching check is refused by name and carries
 * no number: the row that used to read an invented +infinity stress against a zero capacity is gone.
 *
 * The pile is taken as the square of equal area, side Dp x sqrt(pi)/2 = 886.23 mm for Dp 1000, so the section at d/2 is
 * 2 x (443.11 + d/2) mm square. The two engines size the cap differently, so each case carries the fixture that leaves its
 * own cap, and the arithmetic below is read off the sizing lines in each engine, not re-derived.
 *   ECP, the tight fixture: edge distance max(Dp/2 + 100, 200) = 600, cap 1000 + 2 x 600 = 2200 mm, half 1100. Start
 *     thickness max(spacing/3, 400, min(colW, colL)) = 1500, d = 1500 - 75 - 10 = 1415, section 2 x 1150.61 = 2301.22 mm:
 *     50.61 mm wider than the cap each side, so all four sides are cut at the first thickness the loop tries.
 *   ACI, the heavy fixture: the edge overhang is max(0.3 Dp, 150) = 300, so the cap is max(0 + 1000, 400) + 2 x 300 =
 *     1600 mm, half 800. At the start thickness max(300 + 75 + 20, 500 + 150) = 650, d = 555, the section is
 *     2 x 720.61 = 1441.23 mm and it fits with 158.77 mm to spare, so 1000 kN refuses nothing and no load that lets the
 *     loop stop there will. The section grows with the thickness the punching check forces on the cap, and it reaches the
 *     cap at d = 713.77, that is t = 808.77. At 3000 kN the punching capacity is 2874, 3297, 3747 and 4224 kN against a
 *     demand of 4800 kN, so the loop runs on to t = 850, d = 755, section 2 x 820.61 = 1641.23 mm, 41.23 mm wider than the
 *     cap, all four sides cut. The 3000 kN is what keeps the check failing long enough to get there; it is a fixture for
 *     the refusal, not a design.
 */
class PilePunchingRefusalTest {
    private val tight = PileCapInput(
        axialLoad = 1000.0, numberOfPiles = 1, pileDiameter = 1000.0, pileSpacing = 4500.0,
        columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0
    )

    /** The same geometry loaded so the ACI punching check keeps failing until the section reaches that cap. */
    private val heavy = tight.copy(axialLoad = 3000.0)

    /** 4 piles D600 @1800, the fixture the per-direction test already hand-checks, where the section fits. */
    private val fitting = PileCapInput(
        axialLoad = 2000.0, numberOfPiles = 4, pileDiameter = 600.0, pileSpacing = 1800.0,
        columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0
    )

    private fun assertRefused(r: com.civileg.app.domain.calculations.base.PileCapResult) {
        assertNotNull("the refusal is named", r.pilePunchingRefusal)
        assertTrue(r.pilePunchingRefusal!!.contains("not assessed"))
        assertTrue("the reason says no closed section exists", r.pilePunchingRefusal!!.contains("not a closed perimeter"))
        assertFalse("a refused check is not a pass", r.pilePunchingOk)
        assertEquals("no stress is reported", 0.0, r.pilePunchingStress, 0.0)
        assertEquals("no capacity is reported", 0.0, r.pilePunchingCapacity, 0.0)
        assertTrue("the reason is in the cap notes the page prints", r.notes.contains(r.pilePunchingRefusal))
    }

    @Test fun ecpRefusesThePilePunchingWhenTheSectionLeavesTheCap() {
        assertRefused(ECPPileFoundation().designPileCap(tight))
    }

    @Test fun aciRefusesThePilePunchingWhenTheSectionLeavesTheCap() {
        assertRefused(ACIPileFoundation().designPileCap(heavy))
    }

    @Test fun aCapWhosePilePunchingFitsKeepsItsNumbers() {
        val aci = ACIPileFoundation().designPileCap(fitting)
        val ecp = ECPPileFoundation().designPileCap(fitting)
        for (r in listOf(aci, ecp)) {
            assertNull("the check ran, so there is nothing to refuse", r.pilePunchingRefusal)
            assertTrue(r.pilePunchingOk)
            assertTrue(r.pilePunchingCapacity > 0.0 && r.pilePunchingStress > 0.0)
        }
    }
}
