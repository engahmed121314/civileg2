// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC pile cap sizing for n > 4 piles, hand case: 9 piles D600 @1800, col 500x500,
 * P=6000 kN service, fcu=30 entered as f'c = 30, fy=400, cover=75.
 *   Grid 3x3: cap = 500 + 2*180 + 2*1800 = 4460mm (was 2660: outer pile edge at
 *   1800+300 = 2100mm from centre vs cap half-width 1330mm -> piles OUTSIDE the cap)
 *   CAP-THICK-1: the old fixed t = max(300, 300+150) = 450 failed punching honestly
 *   (7.91 vs 1.21 MPa); the thickness now iterates +50mm until punching and one-way
 *   shear pass -> t = 1250mm, d = 1155 with the SBC service factor 1.7 (PILE-LF-1, SBC 304-CR-18 Table 5.3.1b
 *   printed) and f'c = 30. See SBCPileCapThicknessIterationTest; CAP-SHEAR-1's
 *   proportional pile rule, SBC 304-CR-18 13.4.2.5 printed.
 *   Flexure at the final depth (upper layer d = 1130): Mu = 3*1133.33*1.55 = 5270 kN.m, Rn = 5270e6/(0.9*4560*1130^2) = 1.0057,
 *   rho = 0.85*30/400*(1-sqrt(1-2*1.0057/25.5)) -> As = 13220.8 mm2, above min steel 0.0020*4560*1250 = 11400.
 */
class SBCPileCapGridSizingHandCheckTest {
    private val r = SBCPileFoundation().designPileCap(
        PileCapInput(axialLoad = 6000.0, momentX = 0.0, numberOfPiles = 9, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 500.0, columnLength = 500.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun capCoversThreeByThreeGrid() {
        // CAP-EDGE-1: 3 x 1800 + 600 + 2 x 180 = 4560 (pile edge + overhang; was 500 + 2 x 180 + 3600 = 4460)
        assertEquals(4560.0, r.capWidth, 0.1)
        assertEquals(4560.0, r.capLength, 0.1)
        // 3 piles x 1133.33 kN x 1.55 m = 5270 kN.m per direction; the upper layer (d = 1130) governs:
        // As = 13220.8 mm2, above the 0.0020*4560*1250 = 11400 minimum.
        assertEquals(13220.8, r.flexuralReinforcement.requiredArea, 0.5)
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
        assertTrue(r.flexuralReinforcement.area >= 11400.0)  // min steel 0.0020Ag at t = 1250
    }

    @Test fun punchingPassesAtSizedThickness() {
        assertEquals(1250.0, r.capThickness, 0.01)
        assertEquals(1.3340134, r.punchingShearStress, 0.0005)  // 10200e3/(4*(500+1155)*1155)
        assertEquals(1.3556133, r.punchingShearCapacity, 0.0005)  // 0.75*0.33*sqrt(30)
        assertTrue(r.punchingShearOk)
    }
}
