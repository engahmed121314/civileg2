package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI pile cap sizing for n > 4 piles - twin of the SBC case (same ACI 318-14 basis):
 * 9 piles D600 @1800, col 500x500, P=6000 kN service, fcu=30, fy=400, cover=75.
 *   Grid 3x3: cap = 4460mm (was 2660 - outer piles outside the cap, CAP-GRID-1)
 * TEST-ACI-CAP-1: with CAP-THICK-1 the thickness is iterated to h=1300 mm, d = 1205 mm (punching 1.1682 vs 1.2125,
 * one-way 0.5954 vs 0.6246 MPa). R = 6000*1.6/9 = 1066.67 kN, shear span 1680 mm, rho(req) = 0.000775 < rho_min = 0.0035
 *   As = 0.0035*4460*1205 = 18810.05 mm2 (ACI 318-14 Table 8.6.1.1, SBC 304-CR-18 printed); was 15512 at h=450
 */
class ACIPileCapGridSizingHandCheckTest {
    private val r = ACIPileFoundation().designPileCap(
        PileCapInput(axialLoad = 6000.0, momentX = 0.0, numberOfPiles = 9, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 500.0, columnLength = 500.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun capCoversThreeByThreeGrid() {
        // CAP-EDGE-1: 3 x 1800 + 600 + 2 x 180 = 4560 (pile edge + overhang)
        assertEquals(4560.0, r.capWidth, 0.1)
        assertEquals(4560.0, r.capLength, 0.1)
        // rho min: 0.0035*4560*1205 = 19231.8 (bars along x, lower layer)
        assertEquals(19231.8, r.flexuralReinforcement.requiredArea, 5.0)
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
