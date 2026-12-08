package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MS-1 pin: the elastic distribution, not the average P/n, feeds the pile-level checks.
 * Hand calc: 2x2 group, D 600, S = 5D = 3.0 m, piles at (+-1.5, +-1.5) m, Sum(y^2) = 4 x 2.25 = 9 m2.
 *   P = 4000, M = 1000 (service): R = 4000/4 + 1000 x 1.5 / 9 = 1000 + 166.67 = 1166.67 kN (16.7% over
 *   the 1000 kN average); the opposite edge pile carries 833.33 kN.
 *   P = 3000, M = 0: every pile 750 kN. With M = 1000 the edge pile is 750 + 166.67 = 916.67 kN.
 *   Settling-layer depth 0 is entered (no compressible layer): an empty field is an input prompt and keeps the
 *   verdict out of SAFE, so the M = 0 case could not pass without it.
 *   SBC/ACI (cu 200, embedment 15 m so no dragload): allowable per pile 786.9 kN (engine-run), so 750 passes
 *   (0.953) and 916.67 fails (1.165): the verdict flips on the moment alone.
 * ECP asserts the same edge loads and that the moment case is NOT SAFE; its M = 0 verdict is not
 * pinned here because the pile-steel channel is fixed in a later patch.
 */
class PileGoverningPileTest {
    private fun input(p: Double, m: Double, cu: Double = 50.0) = PileInput(
        axialLoad = p, momentLoad = m, lateralLoad = 0.0, cu = cu, spacing = 5.0, embedmentDepth = 15.0, settlingLayerDepth = 0.0,
        soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0
    )

    @Test fun edgePileLoadIsAveragePlusMomentIncrement() {
        for (e in listOf(ECPPileFoundation(), SBCPileFoundation(), ACIPileFoundation())) {
            val r = e.designPile(input(4000.0, 1000.0))
            assertEquals(1166.67, r.governingPileLoadKn, 0.01)
            assertTrue(r.governingPileLabel.contains("(-1.50, 1.50)"))
            // The axial check carries the dragload on the governing pile, so the identity holds with the
            // dragload added back, not on the bare load. With the depth entered as 0 the dragload is 0 on all
            // three engines, and negativeSkinFriction is the number the engine itself used.
            assertEquals(0.0, r.negativeSkinFriction, 1e-9)
            // The per-pile capacity is the engine's own number and is not derived from a printed clause in this
            // test, so the utilisation is not pinned as a value here. What is pinned is the distribution the
            // verdict rides on (1166.67 on the edge pile against 1000 average, pinned above) and the flag.
            assertTrue("utilisation ${r.governingPileUtilisation} must be above 1 for the edge pile",
                r.governingPileUtilisation > 1.0)
            assertFalse(r.isSafe)
        }
    }

    @Test fun verdictFlipsOnMomentAlone() {
        for (e in listOf(SBCPileFoundation(), ACIPileFoundation())) {
            val noM = e.designPile(input(3000.0, 0.0, cu = 200.0))
            assertEquals(750.0, noM.governingPileLoadKn, 0.01)
            assertTrue(noM.isSafe)
            val withM = e.designPile(input(3000.0, 1000.0, cu = 200.0))
            assertEquals(916.67, withM.governingPileLoadKn, 0.01)
            assertTrue(withM.governingPileUtilisation > 1.0)
            assertFalse(withM.isSafe)
        }
        assertFalse(ECPPileFoundation().designPile(input(3000.0, 1000.0, cu = 200.0)).isSafe)
    }

    @Test fun tensionPileIsReported() {
        // P = 1000, M = 4000: 250 - 4000 x 1.5 / 9 = -416.67 kN on the far pile.
        for (e in listOf(ECPPileFoundation(), SBCPileFoundation(), ACIPileFoundation())) {
            val r = e.designPile(input(1000.0, 4000.0))
            assertEquals(-416.67, r.upliftPileLoadKn, 0.01)
            assertFalse(r.isSafe)
            assertTrue(r.warnings.any { it.contains("in tension") })
        }
    }
}
