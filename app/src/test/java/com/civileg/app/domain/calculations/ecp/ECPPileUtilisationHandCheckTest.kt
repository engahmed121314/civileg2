// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * PILE-UTIL-1 hand check (PILE-02 update).
 *
 * Default page inputs: BORED, D 600 mm, L 15 m, 4 piles, 2x2, spacing 3D, P 2000 kN, lateral 100 kN,
 * moment 50 kN.m, clay cu 50 kPa, fcu 30 MPa, fy 400 MPa, cover 75 mm, column 400 x 400 mm, Es not entered.
 *   allowable per pile = group capacity / n = 829.3805 / 4      = 207.3451 kN
 *     (single Q_all 207.3451 x eta 1.0 x 4 = 829.3805; block failure 9792 kN does not govern - GEC-12 7.2.2)
 *   governing pile     = 2000/4 + 50 x 0.90 / 3.24 = 500 + 13.889 = 513.889 kN
 *     (MS-1 elastic distribution at service loads: R = P/n + Mx.y/Sum(y^2), Mx = 50 kN.m, piles at
 *      +/-0.90 m, Sum(y^2) = 4 x 0.81 = 3.24 m2; the worst pile, not the average 500 kN)
 *   design axial       = 513.889 + 445.321 (dragload)           = 959.209 kN
 *   axial ratio        = 959.209 / 207.3451                     = 4.62615  <- governing
 *   settlement ratio   = not computed (Es not entered, a plain prompt asks for it) = excluded
 *   punching ratio     = 0.8976 / 1.4132 (t 850 mm)             = 0.63519
 *   one-way shear      = 0.6718 / 0.7155 (t 850 mm, section d/2) = 0.93880
 *   lateral ratio      = (100/4) / (1444.865/3) = 25 / 481.622  = 0.05191  (GEC-9 6.5.1 hand check in
 *                        PileLateralGec9HandCheckTest: bisection of L = 1.5Bb + f + g)
 *   concrete stress    = 959.209 / (282743 mm2 x 4.0 N/mm2)     = 0.84813
 *   pile steel         = passing, counts 0
 *   utilisation        = max = 4.62615; was 5.39285 before PILE-02 (embedment-factored Qa 186.139 x eta 0.94172)
 */
class ECPPileUtilisationHandCheckTest {
    private val engine = ECPPileFoundation()

    @Test
    fun defaultPageInputsUtilisationIsTheGoverningPerPileRatio() {
        val r = engine.designPile(PileInput(settlingLayerDepth = 13.5))
        assertEquals(207.345, r.groupResult.groupCapacity / 4, 1e-2)
        assertEquals(445.321, r.negativeSkinFriction, 1e-2)
        assertEquals(4.62615, r.utilizationRatio, 1e-4)
        assertFalse(r.isSafe)

        // the design pile is the governing one from the elastic distribution, not the average:
        // 500 + 50 x 0.9 / 3.24 = 513.889 kN (moment 50 kN.m, piles at +/-0.9 m, Sum(y^2) = 3.24 m2)
        val governingPileLoad = 500.0 + 50.0 * 0.9 / 3.24
        val axial = (governingPileLoad + r.negativeSkinFriction) / (r.groupResult.groupCapacity / 4)
        assertEquals(axial, r.utilizationRatio, 1e-9)
    }
}
