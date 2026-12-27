// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACITank
import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import com.civileg.app.domain.calculations.sbc.SBCTank
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A circular tank is a circle, not its bounding square.
 *
 * The tank engines were handed the diameter as both the length and the width (CalculatorEngine sizes a circular tank as
 * sqrt(4A/pi)), and then computed the plan area as L x B. That is the square around the circle: 6 m diameter at 3 m of
 * water read 108.0 m3 against a true 84.82, 27 per cent high, and the base concrete and the steel ratio followed it.
 */
class CircularTankPlanAreaTest {

    @Test
    fun `a circular tank's capacity is the circle`() {
        // pi * 3^2 * 3 = 84.823; the bounding square gave 108.0.
        assertEquals(
            84.82300164692441,
            ECPTank().calculateTank(6000.0, 6000.0, 3300.0, 3000.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED).capacityM3, 1e-9
        )
        assertEquals(
            84.82300164692441,
            ACITank().calculateTank(6000.0, 6000.0, 3300.0, 3000.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED).capacityM3, 1e-9
        )
        assertEquals(
            84.82300164692441,
            SBCTank().calculateTank(6000.0, 6000.0, 3300.0, 3000.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED).capacityM3, 1e-9
        )
    }

    @Test
    fun `the circular base concrete is the circle too`() {
        // wall 2*pi*3*3.3*0.275 = 17.106 m3, base pi*3^2*0.6 = 16.965 m3, total 34.071. The square base gave 21.6 and a
        // total of 38.706, so the concrete and the steel weight off it were 13 per cent high.
        val res = ECPTank().calculateTank(6000.0, 6000.0, 3300.0, 3000.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        assertEquals(275.0, res.wallThickness, 1e-9)
        assertEquals(600.0, res.baseThickness, 1e-9)
        assertEquals(34.070572328181306, res.concreteVolume, 1e-9)
        assertEquals(4088.468679381757, res.steelWeight, 1e-6)
    }

    @Test
    fun `the rectangular tank keeps its rectangle`() {
        val res = ECPTank().calculateTank(6000.0, 6000.0, 3300.0, 3000.0, 35.0, 400.0, TankType.RECTANGULAR_GROUND)
        assertEquals(108.0, res.capacityM3, 1e-9)
    }
}
