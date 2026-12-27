// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 5a/5b: cap minimum steel per ECP 203-2025 6-7-1 items 2 and 3 (6-7-4's slab-on-grade ratios are
 * not the source; the choice is documented in the engine comment).
 *
 * Light case (P = 500 kN service, 4 piles D600 @1800, column 400, fcu 30, fy 400): cap 3200 x 3200 x 600.
 * The flexure demand is below the minimum, so the minimum governs and the pins are pure clause arithmetic:
 *   bottom (6-7-1 item 2, full section b*t): max(0.15% x 3200 x 600, 5 x 12 mm/m floor 565.49 x 3.2 = 1809.6)
 *     = 2880 mm2 (was 0.15% of b*d = 2568, an app value on the effective section)
 *   top (6-7-2-2-6 requires top steel in caps and points to 6-7-4-4): 0.15% of the actual concrete section
 *     for high-strength steel = 0.15% x 3200 x 600 = 2880 mm2 each way, against the five 10 mm bars per
 *     metre floor of 392.70 x 3.2 = 1256.6 mm2, bars at most 200 mm apart
 * Mild steel (fy 240): 0.25% x 3200 x 600 = 4800 mm2.
 */
class ECPCapSteelRulesTest {
    private val engine = ECPPileFoundation()

    private fun cap(fy: Double = 400.0, fcu: Double = 30.0) = engine.designPileCap(
        PileCapInput(
            axialLoad = 500.0, numberOfPiles = 4, pileDiameter = 600.0, pileSpacing = 1800.0,
            columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = fcu, fy = fy
        )
    )

    @Test fun bottomMinimumIsTheFullSectionRatio() {
        val r = cap()
        assertEquals(2880.0, r.flexuralReinforcement.requiredArea, 1e-6)
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }

    @Test fun mildSteelMinimumIsQuarterPercent() {
        val r = cap(fy = 240.0)
        assertEquals(4800.0, r.flexuralReinforcement.requiredArea, 1e-6)
    }

    @Test fun topMatIsIssuedAtFifteenHundredthsPercentAnd200mm() {
        val r = cap()
        val top = r.topReinforcementAlongX!!
        assertEquals(2880.0, top.requiredArea, 1e-6)
        assertTrue(top.area >= top.requiredArea)
        assertTrue(top.spacing <= 200)
        assertEquals(r.topReinforcementAlongX!!.requiredArea, r.topReinforcementAlongY!!.requiredArea, 1e-6)
    }

    @Test fun topMatFollowsTheFcuStepTheClausePrints() {
        // ECP 203-2025 6-7-4: 0.15% at fcu <= 30, 0.18% at fcu >= 40, linear between. At fcu 45 the cap's
        // top mat is 0.18% x 3200 x 600 = 3456 mm2 each way, where the flat 0.15% this used to carry gave 2880.
        val r = cap(fcu = 45.0)
        assertEquals(3456.0, r.topReinforcementAlongX!!.requiredArea, 1e-6)
        assertEquals(r.topReinforcementAlongX!!.requiredArea, r.topReinforcementAlongY!!.requiredArea, 1e-6)
    }

    @Test fun topMatTracksTheMainSteelWhenThatGoverns() {
        // Heavy case (P = 6000 kN, 9 piles D600 @1800, column 600): cap 5000 x 5000 x 1050, so the top mat is
        // 0.15% x 5000 x 1050 = 7875 mm2 each way (the 392.70 x 5.0 = 1963.5 floor stays dormant).
        val r = engine.designPileCap(
            PileCapInput(
                axialLoad = 6000.0, numberOfPiles = 9, pileDiameter = 600.0, pileSpacing = 1800.0,
                columnWidth = 600.0, columnLength = 600.0, cover = 75.0, fcu = 30.0, fy = 400.0
            )
        )
        assertEquals(7875.0, r.topReinforcementAlongX!!.requiredArea, 1e-6)
        assertEquals(15453.53, r.flexuralReinforcement.requiredArea, 0.01)
    }
}
