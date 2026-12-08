package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.PileInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * PILE-AXIAL-1 hand check: the ACI axial check compared the allowable capacity of ONE pile with the TOTAL
 * load on the cap and clamped the utilisation at 200%.
 *
 * Default pile page inputs: 2x2, 4 piles, D 600 mm, L 15 m, P 2000 kN, lateral 100 kN, clay cu 50 kPa,
 * fcu 30, fy 400.
 *   Qa (one pile)          = (494.801 + 127.235)/3 = 207.345 kN (PILE-02 dropped the unsourced end-bearing
 *                            embedment factor min(1.5/5D, 1) = 0.5, which had pinned Qb at 63.617 and Qa at 186.139)
 *   group efficiency       = 1.0 (PILE-02: FHWA GEC-12 7.2.2.2, bored piles in clay; the block capacity
 *                            9792 kN does not govern over 4 x 622.035 = 2488.1 kN). The old pins 0.734944
 *                            (SBC) / 0.795167 (ACI) came from Converse-Labarre variants off the approved
 *                            source list and went with the rewrite -> 829.380 kN group, 207.345 per pile
 *   governing pile (MS-1)  = 2000/4 + 50 x 0.90 / 3.24 = 513.889 kN (the worst pile of the 2x2 group
 *                            under the 50 kN.m service moment; the average 500 kN is not the design load)
 *   dragload (PILE-NSF-4)  = 17.5 * 1.884956 * 5.0 = 164.934 kN. The clay profile now takes the clay adhesion,
 *                            0.35 * 50 = 17.5 kPa, the same unit friction the positive shaft uses (the design
 *                            reference); the old 40.524 kN was the SAND expression 0.3 * 0.7 * 20.475 = 4.30 kPa
 *                            applied to a declared clay soil, which is the wrong mechanism for the soil. The
 *                            depth is entered on the page (PILE-NSF-5) as 5.0 m, and the clay adhesion does
 *                            not read sigma', so the entered depth is the only change here.
 *   design axial per pile  = 513.889 (governing pile) + 164.934 (dragload) = 678.823 kN
 *   settlement             = NOT computed: Es is no longer defaulted (a missing settlement input is a plain
 *                            prompt, PILE-02); the old 72.222 mm pin assumed the removed app default Es
 *   lateral (PILE-02, FHWA GEC-9 6.5, short free-head pile in clay): solve L = 1.5B + f + g with
 *                            f = Hu/(9*cu*B), Mmax = Mt + Hu*(1.5B + f/2), g = sqrt(Mmax/(2.25*cu*B)),
 *                            B = 0.6, cu = 50, Mt = 50/4 = 12.5 kN.m -> Hu = 1443.7 kN, Ha = Hu/3 = 481.230 kN.
 *                            The old 21.477 kN pin came from an unsourced fixity-depth method and went with PILE-02.
 *   utilisation = max(678.823/207.345 = 3.273879 axial, 25/481.230 = 0.20780 lateral) = 3.273879 (AXIAL governs)
 */
class ACIPileAxialUtilisationHandCheckTest {
    private val engine = ACIPileFoundation()

    @Test
    fun utilisationIsTheGoverningPerPileRatioNotAClamp() {
        val r = engine.designPile(PileInput(settlingLayerDepth = 5.0))
        assertEquals(207.345, r.capacityResult.allowableCapacity, 0.01)
        assertEquals(1.0, r.groupResult.efficiencyFactor, 1e-9)
        assertEquals(164.934, r.negativeSkinFriction, 0.01)
        assertFalse(r.settlementResult.computed)
        assertEquals(0.0, r.settlementResult.totalSettlement, 1e-9)
        assertEquals(481.230, r.lateralCapacity, 0.01)
        assertEquals(3.273879, r.utilizationRatio, 1e-5)
        assertFalse(r.isSafe)

        val allowablePerPile = r.capacityResult.allowableCapacity * r.groupResult.efficiencyFactor
        // the design pile is the governing one from the elastic distribution: 500 + 50 x 0.9 / 3.24 = 513.889 kN
        assertEquals(3.273879, (500.0 + 50.0 * 0.9 / 3.24 + r.negativeSkinFriction) / allowablePerPile, 1e-5)
        // the reported utilisation is the largest named ratio, here the axial one (lateral is 25/481.230)
        // Both terms are pinned above: allowable 207.345 kN, dragload 164.934 kN. The governing pile carries
        // 500 + 50 x 0.9 / 3.24 + 164.934 = 678.823 kN, so the ratio is 678.823 / 207.345 = 3.273879.
        assertEquals(3.273879, (500.0 + 50.0 * 0.9 / 3.24 + 164.934) / 207.345, 1e-5)
        assertEquals(3.273879, r.utilizationRatio, 1e-5)
        // The lateral ratio 25 / 481.230 = 0.0519 is far smaller, so the axial ratio is the one reported.
        assertTrue(r.utilizationRatio > 25.0 / 481.230)
    }
}
