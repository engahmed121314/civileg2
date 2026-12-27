// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Table 2-13: a grade of 420 N/mm2 or less may be used with any grade in the first row, fcu
 * 20 to 60, so the band boundary is inclusive at 420. Above 420 the grade needs fcu >= 30; above 500 it
 * needs 35; above 600 it needs 40; above 700 no concrete grade is permitted. A pair in the not-permitted
 * block is refused instead of designed.
 */
class Ecp2025GradePairTest {

    private fun refusesFlexure(fcu: Double, fy: Double): Boolean = try {
        ECPBeam().calculateFlexureReinforcement(
            fcu = fcu,
            fy = fy,
            width = 300.0,
            effectiveDepth = 550.0,
            totalDepth = 620.0,
            designMoment = 150.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        false
    } catch (e: IllegalArgumentException) {
        true
    }

    @Test
    fun `a pair in the not-permitted block is refused`() {
        listOf(25.0 to 500.0, 30.0 to 600.0, 35.0 to 700.0).forEach { (fcu, fy) ->
            assertTrue("fcu $fcu with fy $fy is in the not-permitted block", refusesFlexure(fcu, fy))
        }
    }

    @Test
    fun `permitted pairs still design`() {
        assertFalse("fcu 30 with fy 420 is permitted", refusesFlexure(30.0, 420.0))
        assertFalse("fcu 25 with fy 400 is below the 420 threshold and permitted", refusesFlexure(25.0, 400.0))
    }

    @Test
    fun `fy 420 with fcu 20 is permitted, the band boundary is inclusive at 420`() {
        assertFalse(
            "fcu 20 with fy 420 sits in the table's first row, not the not-permitted block",
            refusesFlexure(20.0, 420.0)
        )
    }
}
