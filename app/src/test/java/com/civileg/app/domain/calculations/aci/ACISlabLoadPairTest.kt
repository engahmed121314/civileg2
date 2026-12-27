// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Both ACI slab pages take ACI 318 5.3.1's pair, 1.2D + 1.6L.
 *
 * Before this, the solid page multiplied (D + L) by one factor, 1.4 - the average of 1.2 and 1.6, exact only where
 * dead equalled live - and the flat page used 1.4D + 1.7L, which is SBC Table 5.3.1 b, not ACI. On D = 6.0 and
 * L = 3.0 the ACI pair gives 12.0 kN/m2, where the solid page gave 12.6 and the flat page 13.5. Both old values are
 * higher than the code's, so no design already issued became unsafe; every flat slab design's numbers move down.
 */
class ACISlabLoadPairTest {

    @Test
    fun thePairIsAciOnePointTwoAndOnePointSix() {
        val (dead, live) = LoadCombination.DEAD_LIVE.getLoadFactors(DesignCode.ACI)
        assertEquals(1.2, dead, 1e-9)
        assertEquals(1.6, live, 1e-9)
    }

    @Test
    fun solidPageFactoredLoadIsTwelve() {
        // D = 6.0, L = 3.0: 1.2 x 6.0 + 1.6 x 3.0 = 7.2 + 4.8 = 12.0
        assertEquals(12.0, aciFactoredLoad(LoadCombination.DEAD_LIVE, 6.0, 3.0), 1e-9)
    }

    @Test
    fun flatPageNoteCarriesTwelve() {
        // 200 mm slab at 25 kN/m3 plus a 1.0 kN/m2 finish is D = 6.0; live 3.0. The core prints its own arithmetic.
        val input = FlatSlabInput(lx = 4000.0, ly = 5000.0, slabThickness = 200.0, floorFinish = 1.0, liveLoad = 3.0)
        val r = ACIFlatSlab().design(input)
        assertTrue(r.codeNotes.any { it.contains("= 12.00 kN/m2") })
    }
}
