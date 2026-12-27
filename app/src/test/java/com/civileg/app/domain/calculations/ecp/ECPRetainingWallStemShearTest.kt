// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.RetainingWallInput
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Finding 35: stem concrete shear strength must be ECP 203-2025 Eq 4-29 (printed 4-19):
 * qcu = 0.16*sqrt(fcu/gamma_c) for members without shear reinforcement.
 * The engine used 0.24*sqrt(fcu/gamma_c) for the stirrup threshold and 0.67*0.24 = 0.1608
 * for the safety limit; now both use the Eq 4-29 value directly.
 *
 * Hand calc: fcu=25, gamma_c=1.5 -> qcu = 0.16*sqrt(25/1.5) = 0.16*4.082483 = 0.653197 MPa.
 */
class ECPRetainingWallStemShearTest {

    private val wall = ECPRetainingWall()

    private fun input(
        waterTableDepth: Double = 10.0,
        fcu: Double = 25.0
    ) = RetainingWallInput(
        4.0, 0.4, 0.25, 2.8, 0.4, 0.6, 1.8,
        18.0, 30.0, 10.0, waterTableDepth,
        fcu, 360.0, 0.5, 200.0
    )

    @Test
    fun `shear check limit equals Eq 4-29 qcu`() {
        val result = wall.designRetainingWall(input())
        val shear = result.safetyChecks.first { it.name == "Shear" }
        assertEquals(0.653197, shear.limit, 1e-5)
        assertEquals(0.653197, 0.16 * Math.sqrt(25.0 / 1.5), 1e-6)
    }

    /**
     * Finding 36: fully submerged stem (water table at/above stem top) - the hydrostatic
     * resultant on the stem is 0.5*gammaw*H^2; the engine used gammaw*H^2 (2x).
     *
     * Hand calc (H=4.0, tBase=0.4 -> stemH=3.6; gamma=18, phi=30 -> Ka=tan^2(30)=1/3; q=10;
     * waterTableDepth=0.2 <= tFooting -> fully submerged):
     *   soil:   Ka*(18-9.81)*3.6^2/2 = 17.6904
     *   water:  9.81*3.6^2/2         = 63.5688  (was 127.1376)
     *   surch.: Ka*10*3.6            = 12.0
     *   total unfactored = 93.2592 -> Vu = 1.6 x 93.2592 = 149.2147 kN/m (was 250.9248)
     */
    @Test
    fun `fully submerged stem shear uses half gamma H squared`() {
        val result = wall.designRetainingWall(input(waterTableDepth = 0.2))
        assertEquals(149.2147, result.stemShear, 0.001)
    }

    @Test
    fun `qcu scales with fcu`() {
        val r40 = wall.designRetainingWall(input(fcu = 40.0))
        val shear = r40.safetyChecks.first { it.name == "Shear" }
        // 0.16*sqrt(40/1.5) = 0.16*5.163978 = 0.826236
        assertEquals(0.826236, shear.limit, 1e-5)
    }
}
