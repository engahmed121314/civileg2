// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * CAP-THICK-1 (ECP): pile cap thickness iterates +50 mm from the ECP lower bound
 * max(spacing/3, 400) until punching (ECP 203-2025 Eq 4-44/4-46) and one-way shear
 * (Eq 4-29, printed 4-19) pass; capped at 2500 mm, where the result still fails honestly.
 *
 * Hand case: P=6000 kN service, 9 piles D600 @ 1800 (3x3), col 500x500, cover 75,
 * fcu=30, fy=400, lf=1.6. Cap 5000x5000 (edge 400). Centre pile inside the
 * perimeter: Vpunch = 9600 - 1066.67 = 8533.33 kN.
 *   Start t=600 (spacing/3): punch 4.08 vs 1.41 MPa and beam 1.2427 vs 0.7155 both fail.
 *   t=1100 (d=1015): bo=6060, punch 1.3873 vs 1.4079 MPa (lambda_s 0.9963 on Eq 4-46-c);
 *   beam: 3 piles beyond the section, Vu=3200 kN -> 0.6305 vs 0.7155 MPa. Both pass.
 *   The 6-7-3-2 d/2 section does not change this case: the grid piles sit at 1800 mm from the
 *   centroid, so at 250+1015/2 = 757.5 mm the nearest row is 1042.5 mm out, far beyond the
 *   half-diameter fringe (300 mm) - the demand and the punching deduction are unchanged. Verified
 *   by re-running the engine after the section change: identical numbers to those above.
 *   Flexure: Mu_x = 1.55m x 1066.67 x 3 = 4960 kNm, K=0.0321, z=964.25
 *     -> As 14788.7 mm2 > min 7612.5 -> 49T20@104 (prov 15393.8).
 *   Before CAP-THICK-1 the same case stopped at t=600 and reported both failures.
 */
class ECPPileCapThicknessIterationTest {

    private val r = ECPPileFoundation().designPileCap(
        PileCapInput(
            axialLoad = 6000.0, numberOfPiles = 9, pileDiameter = 600.0, pileSpacing = 1800.0,
            columnWidth = 500.0, columnLength = 500.0, cover = 75.0, fcu = 30.0, fy = 400.0,
            pileGroupPattern = "3x3"
        )
    )

    @Test fun iteratesToPassingThickness() {
        assertEquals(5000.0, r.capWidth, 0.01)
        assertEquals(1100.0, r.capThickness, 0.01)
        assertEquals(1.3873309, r.punchingShearStress, 0.0005)
        assertEquals(1.4079446, r.punchingShearCapacity, 0.0005)
        assertTrue(r.punchingShearOk)
        assertEquals(0.6305419, r.beamShearStress, 0.0005)
        assertEquals(0.7155418, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
    }

    @Test fun flexureAtFinalDepth() {
        // 4960 kN.m each way: lower layer d = 1015 needs 14788.70, the upper layer (d = 990) needs 15162.15 and governs.
        assertEquals(15162.15, r.flexuralReinforcement.requiredArea, 0.5)
        assertEquals(15707.96, r.flexuralReinforcement.area, 1.0)
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
