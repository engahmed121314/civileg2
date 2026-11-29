package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * PILE-UTIL-1 hand check: the pile page reported UTIL 5235.2% for the default inputs because the utilisation
 * divided the per-pile load by a residual capacity built from a per-pile dragload taken off the GROUP total.
 *
 * Default page inputs: BORED, D 600 mm, L 15 m, 4 piles, 2x2, spacing 3D, P 2000 kN, lateral 100 kN,
 * moment 50 kN.m, clay cu 50 kPa, fcu 30 MPa, fy 400 MPa, cover 75 mm, column 400 x 400 mm.
 *   allowable per pile = 256.825 * 0.94172 (group efficiency) = 241.856 kN
 *   design axial       = 2000/4 + 636.172 (dragload)          = 1136.172 kN
 *   axial ratio        = 1136.172 / 241.856                   = 4.69766
 *   settlement ratio   = 102.236 / 25.0                       = 4.08944
 *   punching ratio     = 1.2816 / 1.4132                      = 0.90687
 *   one-way shear      = 0.5362 / 0.7155                      = 0.74941
 *   lateral ratio      = 100 / 2892.857                       = 0.03457
 *   pile steel         = passing, counts 0
 *   utilisation        = max = 4.69766 (governing: axial capacity with dragload), was 52.352 (5235%)
 */
class ECPPileUtilisationHandCheckTest {
    private val engine = ECPPileFoundation()

    @Test
    fun defaultPageInputsUtilisationIsTheGoverningPerPileRatio() {
        val r = engine.designPile(PileInput())
        assertEquals(241.856, r.capacityResult.allowableCapacity * r.groupResult.efficiencyFactor, 1e-2)
        assertEquals(636.172, r.negativeSkinFriction, 1e-2)
        assertEquals(4.69766, r.utilizationRatio, 1e-4)
        assertFalse(r.isSafe)

        val axial = (500.0 + r.negativeSkinFriction) / (r.capacityResult.allowableCapacity * r.groupResult.efficiencyFactor)
        val settlement = r.settlementResult.totalSettlement / r.settlementResult.allowableSettlement
        assertEquals(maxOf(axial, settlement), r.utilizationRatio, 1e-9)
    }
}
