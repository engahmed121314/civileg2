// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACITank
import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.base.TankWaterDepth
import com.civileg.app.domain.calculations.ecp.ECPTank
import com.civileg.app.domain.calculations.sbc.SBCTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The water depth the design used, carried on the result and read by every surface that draws a water level.
 *
 * The sheet drew "height - 300", the PDF fallback drew "height x 0.85" and the screen drew "height - 300" again, while
 * the page floors the depth it designs for at 100 mm. For a tank 350 mm tall the design uses 100 mm and all three drew
 * 50 mm. One number now: TankWaterDepth states the page's rule, the engine carries the depth it was given, and the
 * sheet, the PDF drawing and the screen read it.
 */
class TankWaterDepthTest {

    @Test
    fun thePagesDepthRuleIsTheFreeboardFlooredAt100mm() {
        // 300 mm freeboard off the height, never below 100 mm.
        assertEquals(2700.0, TankWaterDepth.forHeightMm(3000.0), 1e-9)
        assertEquals(100.0, TankWaterDepth.forHeightMm(400.0), 1e-9)
        // The case the surfaces got wrong: 350 - 300 = 50, and the design uses 100.
        assertEquals(100.0, TankWaterDepth.forHeightMm(350.0), 1e-9)
        assertEquals(150.0, TankWaterDepth.forHeightMm(450.0), 1e-9)
    }

    @Test
    fun everyEngineCarriesTheDepthItDesignedFor() {
        val depth = 2700.0
        // The plan area each shape is designed on: the square for the rectangular tanks, and pi D^2/4 for the circular
        // one, where the side handed to the engine is the diameter.
        val square = 25.0
        val circle = Math.PI * 5.0 * 5.0 / 4.0
        val results = listOf(
            Triple("ECP rectangular", ECPTank().calculateTank(5000.0, 5000.0, 3000.0, depth, 30.0, 420.0, TankType.RECTANGULAR_GROUND), square),
            Triple("ECP circular", ECPTank().calculateTank(5000.0, 5000.0, 3000.0, depth, 30.0, 420.0, TankType.CIRCULAR_GROUND), circle),
            Triple("ACI rectangular", ACITank().calculateTank(5000.0, 5000.0, 3000.0, depth, 30.0, 420.0, TankType.RECTANGULAR_GROUND), square),
            Triple("SBC rectangular", SBCTank().calculateTank(5000.0, 5000.0, 3000.0, depth, 30.0, 420.0, TankType.RECTANGULAR_GROUND), square)
        )
        results.forEach { (name, r, planArea) ->
            assertEquals("$name: the depth the design used", depth, r.waterDepthMm, 1e-9)
            // The carried depth is the one behind the numbers on the sheet, not a copy that could drift from them:
            // capacity = plan area x depth, and the base pressure = unit weight of water x depth.
            assertEquals("$name: capacity is the plan area x the carried depth", planArea * r.waterDepthMm / 1000.0, r.capacityM3, 1e-6)
            assertEquals("$name: the base pressure is the carried depth x 9.81", 9.81 * r.waterDepthMm / 1000.0, r.pressure, 1e-6)
        }
    }

    @Test
    fun aShortTankCarriesTheFlooredDepthNotTheSubtraction() {
        // 350 mm tall: the page designs for 100 mm, so the result carries 100 and not 50.
        val height = 350.0
        val depth = TankWaterDepth.forHeightMm(height)
        val r = ECPTank().calculateTank(5000.0, 5000.0, height, depth, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertEquals(100.0, r.waterDepthMm, 1e-9)
        assertTrue("the design used the floored depth for its pressure: ${r.pressure}", r.pressure > 0.0)
    }
}
