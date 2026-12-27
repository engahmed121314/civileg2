// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
 * Case A: P 600, D 600, 3.5 D, embedment 15 m, settling-layer depth 0 entered (no compressible layer, no dragload; an empty field would be a prompt and keep the page out of SAFE), Es 20, 25 mm, entered group moment 6,000 kN.m
 *   (1,500 kN.m per pile of 4). The design moment is the entered head moment or the moment at the APPLIED
 *   lateral load, whichever is larger: 1,500 + 25 x (1.5 x 0.6 + 0.5 x 0.092593) = 1,523.657 kN.m, the
 *   entered moment governing. Hand calc of the shaft steel (ECP 3-2-1-2 case (ب) brace 1.0 at e/t 1.61):
 *     d = 600 - 75 - 20 = 505 mm, d' = 85 mm, lever arm 420 mm, Ag = 282,743 mm2
 *     Mu = 1,523.657 x 1.6 = 2,437.85e6 N.mm
 *     concrete = 0.45 x 30 x 282,743 / 1.5 = 2,544,690 N;  concrete x lever/2 = 534.38e6 N.mm
 *     steel demand = 2,437.85e6 - 534.38e6 = 1,903.47e6 N.mm
 *     As = 1,903.47e6 / ((400/1.15) x 420) = 13,030 mm2 = 4.61% of Ag, over the 4% maximum (11,310 mm2)
 *   so the page is NOT SAFE and the required area is the demand, never clamped to 11,310.
 * Case B: D 1200 (same input) keeps the shaft at 2.72% and the page SAFE.
 * Case C: cap flexure. P 100000 kN, 4 piles at 3.0 m, fcu 25: K still exceeds K_bal at the 2500 mm limit, so
 *   no steel is issued (bars 0, required 0) and flexureOverReinforced is set; the verdict is gated on it.
 */
class ECPSteelChannelTest {
    private fun input(d: Double, m: Double = 0.0) = PileInput(axialLoad = 600.0, pileDiameter = d, spacing = 3.5,
        embedmentDepth = 15.0, settlingLayerDepth = 0.0, soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0, momentLoad = m)

    @Test fun overMaximumShaftIsNotSafeAndReportsTheDemand() {
        val r = ECPPileFoundation().designPile(input(600.0, m = 6000.0))
        val ag = Math.PI * 600.0 * 600.0 / 4.0
        assertFalse(r.isSafe)
        assertFalse(r.pileReinforcement.isSafe)
        assertTrue(r.pileReinforcement.requiredLongitudinalArea > 0.04 * ag)
        assertEquals(13030.0, r.pileReinforcement.requiredLongitudinalArea, 50.0)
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
