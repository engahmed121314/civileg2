// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 clause 2-2-5-1 lists the reinforcement bar grades: plain bars at 240 N/mm2 and ribbed
 * bars at 350, 400, 420, 500, 600 and 700. No bar grade lies between 240 and 350, so a design value in
 * that band is refused instead of taking the ordinary mild steel floor of 0.25% that clause
 * 4-2-1-2-ح item 1 gives that class.
 */
class Ecp2025Fy280GradeTest {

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
    fun `a value in the 240 to 350 band takes no mild steel floor`() {
        assertEquals(
            EcpMinSteel.floorRatio(30.0, 350.0),
            EcpMinSteel.floorRatio(30.0, 280.0),
            1e-12
        )
    }

    @Test
    fun `flexure refuses a grade the code does not list`() {
        assertTrue("fy 280 is not a bar grade of clause 2-2-5-1", refusesFlexure(30.0, 280.0))
    }

    @Test
    fun `flexure still designs the legal grades on both sides of the gap`() {
        assertFalse("fy 240 (plain) must design", refusesFlexure(30.0, 240.0))
        assertFalse("fy 350 (ribbed) must design", refusesFlexure(30.0, 350.0))
    }
}
