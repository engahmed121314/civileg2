package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileCapInput
import com.civileg.app.domain.PileInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Steel channel and cap-flexure gate (ECP). Before this change a failing pile-steel check reported a flat
 * utilisation of 1.0 and the verdict tested utilisation <= 1.0, so the page read SAFE with the shaft over its
 * maximum ratio; the required area was also clamped to the 4% maximum so it printed the limit as the demand.
 *
 * Case A: P 600, D 600, 3.5 D, embedment 15 m (no dragload), Es 20, 25 mm. The shaft moment is the larger of
 *   the entered M/n and the lateral-model moment at ULTIMATE lateral capacity; here that demand is 52,982 mm2
 *   = 18.74% of Ag = 282,743 mm2 (engine-run), far over the 4% maximum (11,310 mm2). Old page: SAFE (util 1.0);
 *   now NOT SAFE, required area = the demand, not 11,310.
 * Case B: D 1200 (same input) keeps the shaft at 2.72% and the page SAFE.
 * Case C: cap flexure. P 100000 kN, 4 piles at 3.0 m, fcu 25: K still exceeds K_bal at the 2500 mm limit, so
 *   no steel is issued (bars 0, required 0) and flexureOverReinforced is set; the verdict is gated on it.
 */
class ECPSteelChannelTest {
    private fun input(d: Double) = PileInput(axialLoad = 600.0, pileDiameter = d, spacing = 3.5, embedmentDepth = 15.0,
        soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0)

    @Test fun overMaximumShaftIsNotSafeAndReportsTheDemand() {
        val r = ECPPileFoundation().designPile(input(600.0))
        val ag = Math.PI * 600.0 * 600.0 / 4.0
        assertFalse(r.isSafe)
        assertFalse(r.pileReinforcement.isSafe)
        assertTrue(r.pileReinforcement.requiredLongitudinalArea > 0.04 * ag)
        assertEquals(52982.0, r.pileReinforcement.requiredLongitudinalArea, 50.0)
        assertTrue(r.warnings.any { it.contains("cannot be reinforced within the limit") })
    }

    @Test fun adequateShaftStaysSafe() {
        val r = ECPPileFoundation().designPile(input(1200.0))
        assertTrue(r.pileReinforcement.isSafe)
        assertTrue(r.isSafe)
    }

    @Test fun capFlexureOverLimitIssuesNoSteel() {
        val c = ECPPileFoundation().designPileCap(PileCapInput(axialLoad = 100000.0, numberOfPiles = 4, pileDiameter = 600.0,
            pileSpacing = 3000.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 25.0, fy = 400.0))
        assertTrue(c.flexureOverReinforced)
        assertEquals(0, c.flexuralReinforcement.bars)
        assertEquals(0.0, c.flexuralReinforcement.requiredArea, 0.0)
    }
}
