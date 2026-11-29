package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC pile cap sizing for n > 4 piles, hand case: 9 piles D600 @1800, col 500x500,
 * P=6000 kN service, fcu=30 (f'c=24), fy=400, cover=75.
 *   Grid 3x3: cap = 500 + 2*180 + 2*1800 = 4460mm (was 2660: outer pile edge at
 *   1800+300 = 2100mm from centre vs cap half-width 1330mm -> piles OUTSIDE the cap)
 *   t = max(300, 300+150) = 450; d = 355; Pu = 9600 kN
 *   shearSpan = (4460-500)/2 - 300 = 1680mm; Mu = 1066.7*1.68 = 1792 kNm
 *   rn = 3.542, rho = 0.009797 -> As = 15512 mm2 > AsMin 3613
 *   punching: bo = 3420, stress = 9600e3/(3420*355) = 7.91 MPa vs 0.75*0.33*sqrt(24) = 1.21 -> FAILS honestly (cap too thin)
 */
class SBCPileCapGridSizingHandCheckTest {
    private val r = SBCPileFoundation().designPileCap(
        PileCapInput(axialLoad = 6000.0, momentX = 0.0, numberOfPiles = 9, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 500.0, columnLength = 500.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun capCoversThreeByThreeGrid() {
        assertEquals(4460.0, r.capWidth, 0.1)
        assertEquals(4460.0, r.capLength, 0.1)
        assertEquals(15511.8, r.flexuralReinforcement.requiredArea, 5.0)
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }

    @Test fun punchingFailsHonestlyOnThinCap() {
        assertEquals(7.907, r.punchingShearStress, 0.01)
        assertEquals(1.2125, r.punchingShearCapacity, 0.001)
        assertFalse(r.punchingShearOk)
    }
}
