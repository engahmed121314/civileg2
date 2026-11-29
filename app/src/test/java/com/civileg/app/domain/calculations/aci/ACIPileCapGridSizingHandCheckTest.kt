package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI pile cap sizing for n > 4 piles - twin of the SBC case (same ACI 318-14 basis):
 * 9 piles D600 @1800, col 500x500, P=6000 kN service, fcu=30, fy=400, cover=75.
 *   Grid 3x3: cap = 4460mm (was 2660 - outer piles outside the cap, CAP-GRID-1)
 *   As = 15512 mm2 (hand: rn = 3.542 MPa, rho = 0.009797, d = 355)
 */
class ACIPileCapGridSizingHandCheckTest {
    private val r = ACIPileFoundation().designPileCap(
        PileCapInput(axialLoad = 6000.0, momentX = 0.0, numberOfPiles = 9, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 500.0, columnLength = 500.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun capCoversThreeByThreeGrid() {
        assertEquals(4460.0, r.capWidth, 0.1)
        assertEquals(4460.0, r.capLength, 0.1)
        assertEquals(15511.8, r.flexuralReinforcement.requiredArea, 5.0)
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
