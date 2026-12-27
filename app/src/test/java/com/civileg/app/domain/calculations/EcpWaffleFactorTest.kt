// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit-D findings #1/#2 on the ECP waffle rib: the factored load is applied once (no second 1.4) and no phi sits on top of the
 * ECP partial factors (gamma_c 1.5, gamma_s 1.15, K-method).
 * Hand check: fcu 30, fy 400, bw 150, h 300, s 600, L 6000, factored wu 10 kN/m2 passed in once:
 *  w = 10 x 0.6 = 6 kN/m, Mu = 6 x 6^2/8 = 27.0 kN.m, d = 266 mm, fcd = 0.67 x 30/1.5 = 13.4, fyd = 400/1.15
 *  As = 326.50 mm2 at d 266 (same arithmetic as WaffleRibHandCalcTest). A second 1.4 would need Mu = 37.8 kN.m and more steel.
 *  The design takes two dia 16 in one row, so the requirement is read at that row's d = 300 - 20 - 8 - 8 = 264 mm and
 *  comes to 329.65 mm2, not the 326.50 of the single-row 12 mm section.
 */
class EcpWaffleFactorTest {
    @Test fun ribSteelMatchesSingleFactoredKMethod() {
        val r = ECPWaffleSlabDesign().designRib(30.0, 400.0, 150.0, 300.0, 600.0, 6000.0, 10.0, LoadCombination.DEAD_LIVE)
        assertEquals(329.6494033983127, r.flexureReinforcement.requiredArea, 0.05)
    }

    @Test fun anExtraFactorOnTheLoadAsksForMoreSteel() {
        val once = ECPWaffleSlabDesign().designRib(30.0, 400.0, 150.0, 300.0, 600.0, 6000.0, 10.0, LoadCombination.DEAD_LIVE)
        val twice = ECPWaffleSlabDesign().designRib(30.0, 400.0, 150.0, 300.0, 600.0, 6000.0, 14.0, LoadCombination.DEAD_LIVE)
        assertTrue(twice.flexureReinforcement.requiredArea > once.flexureReinforcement.requiredArea * 1.25)
    }
}
