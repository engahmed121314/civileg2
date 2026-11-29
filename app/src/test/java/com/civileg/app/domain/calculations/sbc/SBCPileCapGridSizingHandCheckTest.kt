package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC pile cap sizing for n > 4 piles, hand case: 9 piles D600 @1800, col 500x500,
 * P=6000 kN service, fcu=30 (f'c=24), fy=400, cover=75.
 *   Grid 3x3: cap = 500 + 2*180 + 2*1800 = 4460mm (was 2660: outer pile edge at
 *   1800+300 = 2100mm from centre vs cap half-width 1330mm -> piles OUTSIDE the cap)
 *   CAP-THICK-1: the old fixed t = max(300, 300+150) = 450 failed punching honestly
 *   (7.91 vs 1.21 MPa); the thickness now iterates +50mm until punching and one-way
 *   shear pass -> t = 1850mm, d = 1755 (see SBCPileCapThicknessIterationTest).
 *   Flexure at the final depth: As req 2846.5 mm2, min steel 0.0020*4460*1850 = 16502 governs.
 */
class SBCPileCapGridSizingHandCheckTest {
    private val r = SBCPileFoundation().designPileCap(
        PileCapInput(axialLoad = 6000.0, momentX = 0.0, numberOfPiles = 9, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 500.0, columnLength = 500.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun capCoversThreeByThreeGrid() {
        assertEquals(4460.0, r.capWidth, 0.1)
        assertEquals(4460.0, r.capLength, 0.1)
        assertEquals(2846.49, r.flexuralReinforcement.requiredArea, 0.5)
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
        assertTrue(r.flexuralReinforcement.area >= 16502.0)  // min steel 0.0020Ag at t = 1850
    }

    @Test fun punchingPassesAtSizedThickness() {
        assertEquals(1850.0, r.capThickness, 0.01)
        assertEquals(0.6064396, r.punchingShearStress, 0.0005)
        assertEquals(1.2124974, r.punchingShearCapacity, 0.0005)
        assertTrue(r.punchingShearOk)
    }
}
