package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * PILE-SETTLE-1 hand check: the ECP immediate-settlement formula was converted from metres to millimetres
 * twice, so every settlement it reported was 1000x too large.
 *
 * Default page inputs: BORED, D = 600 mm, L = 15 m, 4 piles, P = 2000 kN, clay cu = 50 kPa, Es = 25 MPa,
 * bored type factor 1.2.
 *   Q per pile     = 2000 / 4 = 500.0 kN
 *   sqrt(D)        = sqrt(0.6) = 0.7745967
 *   Si             = 500 * 0.7745967 / (25 * 15) * 1.2 = 387.2983 / 375 * 1.2 = 1.0327955 * 1.2 = 1.2393546 mm
 *   Consolidation  = 0.225/1.8 * 2.0 * log10((288 + 442.10)/288) * 1000 = 100.997 mm  (already mm, unchanged)
 *   Total          = 102.236 mm  (was 1340.352 mm), so the 25 mm limit still fails, for a real 102 mm.
 */
class ECPPileSettlementUnitHandCheckTest {
    private val engine = ECPPileFoundation()

    @Test
    fun immediateSettlementIsMillimetresNotThousandths() {
        val r = engine.calculateSettlement(PileInput())
        assertEquals(1.23935, r.immediateSettlement, 1e-4)
        assertEquals(100.997, r.consolidationSettlement, 1e-2)
        assertEquals(102.236, r.totalSettlement, 1e-2)
        assertFalse(r.isOk)
    }
}
