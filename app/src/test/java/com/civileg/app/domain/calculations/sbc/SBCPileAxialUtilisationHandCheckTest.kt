package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * PILE-AXIAL-1 hand check: the SBC axial check compared the allowable capacity of ONE pile with the TOTAL
 * load on the cap and clamped the utilisation at 200%.
 *
 * Default pile page inputs: 2x2, 4 piles, D 600 mm, L 15 m, P 2000 kN, lateral 100 kN, clay cu 50 kPa,
 * fcu 30, fy 400.
 *   Qa (one pile)          = 186.139 kN (PILE-GEO-1: the design reference clay, bored alpha 0.35, was 179.071);  group efficiency 0.734944  -> 136.80 kN allowable per pile
 *   design axial per pile  = 2000/4 + 40.524 (dragload, PILE-NSF-2: 0.3*0.7*20.475*pi*0.6*5; was 35.118) = 540.524 kN -> axial ratio 3.951
 *   settlement per pile    = 500/(7500*0.6)*0.5*1000 = 55.556 mm + 30% = 72.222 mm -> ratio 2.889
 *   cap punching 1.0911/1.2125 = 0.900, one-way 0.4760/0.6246 = 0.762 (SBC factor 1.7, PILE-LF-1; both below the lateral ratio)
 *   lateral: momentCapacity = 2*50*0.36 = 36 kN.m/m;
 *            dfix = 0.9 + sqrt(0.81 + 72/270) = 1.93763 m;
 *            Hu = 9*50*0.6*(1.93763+0.9)/(1.93763+0.9+15) = 42.954 kN; Ha = Hu/2 = 21.477 kN
 *            -> lateral ratio 100/21.477 = 4.6564 (GOVERNING)
 *   utilisation = 4.6564 (was 2.0, the clamp)
 */
class SBCPileAxialUtilisationHandCheckTest {
    private val engine = SBCPileFoundation()

    @Test
    fun utilisationIsTheGoverningPerPileRatioNotAClamp() {
        val r = engine.designPile(PileInput())
        assertEquals(186.139, r.capacityResult.allowableCapacity, 0.01)
        assertEquals(0.734944, r.groupResult.efficiencyFactor, 1e-5)
        assertEquals(40.524, r.negativeSkinFriction, 0.01)
        assertEquals(72.222, r.settlementResult.totalSettlement, 0.01)
        assertEquals(21.477, r.lateralCapacity, 0.01)
        assertEquals(4.6564, r.utilizationRatio, 1e-3)
        assertFalse(r.isSafe)

        // the axial ratio is per pile and is no longer the total load over a per-pile capacity
        val allowablePerPile = r.capacityResult.allowableCapacity * r.groupResult.efficiencyFactor
        assertEquals(3.951, (500.0 + r.negativeSkinFriction) / allowablePerPile, 1e-3)
        // and the reported utilisation is the largest named ratio, here the lateral one
        assertEquals(100.0 / r.lateralCapacity, r.utilizationRatio, 1e-9)
    }
}
