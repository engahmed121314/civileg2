// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * The active thrust the wall's factors were computed on, and the parts it is made of.
 *
 * The page used to print its own dry formula, 0.5*ka*gamma*H^2 + ka*q*H, as "PA (ACTIVE THRUST, RANKINE)". That is
 * the total only while the wall is dry: with water at 2.0 m it printed 61.33 against the engine's 74.41, a thrust 17
 * per cent below the one the stability factors used, and PS never printed because the surcharge is a part of the
 * total rather than a separate thrust.
 *
 * Worked case: H 4 m, stem 0.4/0.25, B 2.0, tF 0.4, toe 0.6, heel 1.0, gamma 18, phi 30 (ka = 1/3), q 10.
 *   dry (water table at 5.0 m, below the base):
 *     soil      = 0.5*ka*gamma*H^2                      = 48.0000
 *     surcharge = ka*q*H                                = 13.3333
 *     water     = 0                                     =  0.0000
 *     PA        = 61.3333 kN/m
 *   water at 2.0 m (hSoil 2.0, hWater 2.0, gamma_sub 8.19):
 *     soil      = 0.5*(1/3)*18*2^2 + (1/3)*18*2*2 + 0.5*(1/3)*8.19*2^2 = 12.0000 + 24.0000 + 5.4600 = 41.4600
 *     surcharge = (1/3)*10*4                                            = 13.3333
 *     water     = 0.5*9.81*2^2                                          = 19.6200
 *     PA        = 74.4133 kN/m
 */
class RetainingWallThrustComponentsTest {

    private fun wall(waterTableDepth: Double) = ECPRetainingWall().designRetainingWall(
        RetainingWallInput(
            wallHeight = 4.0, stemBaseThickness = 0.4, stemTopThickness = 0.25, baseWidth = 2.0,
            baseThickness = 0.4, toeLength = 0.6, heelLength = 1.0, soilDensity = 18.0, frictionAngle = 30.0,
            surchargeLoad = 10.0, waterTableDepth = waterTableDepth, fcu = 25.0, fy = 400.0
        )
    )

    @Test
    fun dryWall_soilPlusSurchargeIsTheTotal() {
        val r = wall(5.0)
        assertEquals(48.0000, r.paSoil, 1e-4)
        assertEquals(13.3333, r.paSurcharge, 1e-4)
        assertEquals(0.0, r.paWater, 1e-9)
        assertEquals(61.3333, r.paTotal, 1e-4)
        // The surcharge the design ran with, carried on the result: the sheet prints this input, it does not re-derive it.
        assertEquals(10.0, r.surchargeKpa, 1e-9)
        assertEquals(r.paTotal, r.paSoil + r.paSurcharge + r.paWater, 1e-9)
        // The total is the one the factors used, checked against the engine's own sliding factor rather than against
        // arithmetic of mine: (mu*W + 0.5*Pp)/Pa, with W = 114.05 and Pp = 0.5*18*0.4^2*3 = 4.32.
        assertEquals(r.slidingFS, (0.5 * 114.05 + 0.5 * 4.32) / r.paTotal, 1e-9)
    }

    @Test
    fun waterAt2m_addsItsOwnTriangleAndTheTotalIsNotTheDryFormula() {
        val r = wall(2.0)
        assertEquals(41.4600, r.paSoil, 1e-4)
        assertEquals(13.3333, r.paSurcharge, 1e-4)
        assertEquals(19.6200, r.paWater, 1e-4)
        assertEquals(74.4133, r.paTotal, 1e-4)
        assertEquals(r.paTotal, r.paSoil + r.paSurcharge + r.paWater, 1e-9)
        // The formula the page printed is 0.5*ka*gamma*H^2 + ka*q*H = 48.0 + 13.3333 = 61.3333 kN/m on this wall.
        // It is recorded here as a literal rather than recomputed into an assertion: a test that rebuilds the
        // expression it is checking cannot fail, and the 17 per cent gap to 74.4133 is the point of the case.
        assertTrue("the printed PA must be the total, not the dry 61.3333", r.paTotal > 71.3333)
    }
}
