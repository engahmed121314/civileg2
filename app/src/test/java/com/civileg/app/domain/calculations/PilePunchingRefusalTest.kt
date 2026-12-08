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
 * A pile whose critical section leaves the cap on every side has no closed perimeter, so the punching check is refused by
 * name and carries no number: the row that used to read an invented +infinity stress against a zero capacity is gone.
 *
 * The fixture is one pile, Dp 1000, spacing 4500, column 400 x 400, cover 75. The pile is taken as the square of equal area,
 * side 1000 x sqrt(pi)/2 = 886.23 mm, so the section at d/2 is 2 x (443.11 + d/2) mm square.
 *   ECP: edge distance max(Dp/2 + 100, 200) = 600, cap 1000 + 2 x 600 = 2200 mm, half 1100. Start thickness
 *     max(spacing/3, 400, min(colW, colL)) = 1500, d = 1500 - 75 - 10 = 1415, section 2 x 1150.61 = 2301.22 mm: 50.61 mm
 *     wider than the cap each side, so all four sides are cut.
 *   ACI: cap max(0 + 1000, 400) + 2 x 180 = 1360 mm, half 680. Start thickness max(300 + 75 + 20, 500 + 150) = 650,
 *     d = 650 - 75 - 20 = 555, section 2 x 720.61 = 1441.22 mm: 40.61 mm wider than the cap each side, all four cut.
 * Both refuse at the first thickness the loop tries, so the refusal does not depend on the load or on any other check.
 */
class PilePunchingRefusalTest {
    private val tight = PileCapInput(
        axialLoad = 1000.0, numberOfPiles = 1, pileDiameter = 1000.0, pileSpacing = 4500.0,
        columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0
    )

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
        assertRefused(ACIPileFoundation().designPileCap(tight))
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
