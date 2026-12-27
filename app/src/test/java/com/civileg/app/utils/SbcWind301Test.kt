// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Hand values from SBC 301-CR-2018 Table 27-2, Eq 27-1, Figure 27-2, 27.1.5.1, 26.9. */
class SbcWind301Test {
    @Test fun `Kz matches Table 27-2 rows`() {
        val tbl = listOf(
            Triple(SbcExposure.B, 10.0, 0.72), Triple(SbcExposure.B, 20.0, 0.88), Triple(SbcExposure.B, 40.0, 1.07), Triple(SbcExposure.B, 150.0, 1.56),
            Triple(SbcExposure.C, 10.0, 1.00), Triple(SbcExposure.C, 20.0, 1.16), Triple(SbcExposure.C, 40.0, 1.34), Triple(SbcExposure.C, 150.0, 1.77),
            Triple(SbcExposure.D, 10.0, 1.18), Triple(SbcExposure.D, 20.0, 1.33), Triple(SbcExposure.D, 40.0, 1.50), Triple(SbcExposure.D, 150.0, 1.89),
            Triple(SbcExposure.B, 3.0, 0.59), Triple(SbcExposure.C, 3.0, 0.86), Triple(SbcExposure.D, 3.0, 1.04)
        )
        for ((e, z, k) in tbl) assertEquals("$e z=$z", k, SbcWind301.kz(e, z), 0.006)
    }

    @Test fun `velocity pressure Eq 27-1`() {
        // exposure C, z = 10 m, V = 40 m/s, Kzt 1: 0.613 x 1.0004 x 0.85 x 1600 = 834 N/m2
        assertEquals(0.834, SbcWind301.qz(SbcExposure.C, 10.0, 40.0), 0.002)
    }

    @Test fun `leeward and side Cp from Figure 27-2`() {
        assertEquals(-0.5, SbcWind301.cpLeeward(0.7), 1e-9)
        assertEquals(-0.3, SbcWind301.cpLeeward(2.0), 1e-9)
        assertEquals(-0.2, SbcWind301.cpLeeward(5.0), 1e-9)
        assertEquals(-0.4, SbcWind301.cpLeeward(1.5), 1e-9)
    }

    @Test fun `rigid building uses G 0_85 and base shear obeys the 0_8 kN per m2 wall minimum`() {
        val r = WindLoadCalculator().calculate(WindLoadInput(basicWindSpeed = 20.0, terrainCategory = TerrainCategory.SUBURBAN,
            buildingHeight = 9.0, buildingWidth = 20.0, buildingDepth = 10.0, numberOfFloors = 3,
            topographyFactor = 1.0, openingsInWindward = false, naturalFrequency = 1.0, dampingRatio = 0.02))
        assertEquals(0.85, r.gustFactor, 1e-9)
        assertTrue(r.totalBaseShear >= 0.8 * 20.0 * 9.0 - 1e-6)
        assertTrue("basis names the rigid value: ${r.gustFactorBasis}", r.gustFactorBasis.contains("Rigid"))
    }

    @Test fun `flexible structure without a first mode is refused, not designed on the rigid G`() {
        try {
            WindLoadCalculator().calculate(WindLoadInput(basicWindSpeed = 40.0, terrainCategory = TerrainCategory.SUBURBAN,
                buildingHeight = 100.0, buildingWidth = 30.0, buildingDepth = 30.0, numberOfFloors = 25,
                topographyFactor = 1.0, openingsInWindward = false,
                isFlexibleStructure = true, naturalFrequency = 0.0, dampingRatio = 0.02))
            fail("a flexible structure with no first mode must not return the rigid gust factor")
        } catch (e: IllegalArgumentException) {
            assertTrue("names the missing input: ${e.message}", e.message!!.contains("naturalFrequency"))
        }
    }

    @Test fun `windward pressure at roof uses qh G 0_8`() {
        val r = WindLoadCalculator().calculate(WindLoadInput(basicWindSpeed = 40.0, terrainCategory = TerrainCategory.OPEN_TERRAIN,
            buildingHeight = 10.0, buildingWidth = 20.0, buildingDepth = 20.0, numberOfFloors = 2,
            topographyFactor = 1.0, openingsInWindward = false, naturalFrequency = 1.0, dampingRatio = 0.02))
        // exposure C, qh = 0.834 kN/m2; windward 0.834 x 0.85 x 0.8 = 0.567
        assertEquals(0.567, r.externalPressureWindward, 0.003)
        assertEquals(-0.5 * 0.834 * 0.85, r.externalPressureLeeward, 0.003)
        assertEquals(0.18 * 0.834, r.internalPressure, 0.002)
    }

    @Test fun `Kz basis prints the substitution a reader can check`() {
        val r = WindLoadCalculator().calculate(WindLoadInput(basicWindSpeed = 30.0, terrainCategory = TerrainCategory.SUBURBAN,
            buildingHeight = 20.0, buildingWidth = 15.0, buildingDepth = 10.0, numberOfFloors = 5,
            topographyFactor = 1.0, openingsInWindward = false, naturalFrequency = 1.0, dampingRatio = 0.02))
        // 2.01 (20.0/365)^(2/7.0) = 0.8767, and the line also states 0.88 to two places, which is the precision
        // the Kz column and the PDF row print, so the sheet never shows two unexplained values for one Kz.
        assertEquals(
            "Kz = 2.01 (20.0/365)^(2/7.0) = 0.8767, 0.88 to two places, exposure B (SBC 301 Table 26-2; Table 27-2 note 1)",
            r.kzBasis
        )
    }

    @Test fun `flexible gust factor is larger than the rigid value`() {
        val gf = SbcWind301.gustFlexible(SbcExposure.B, 40.0, 100.0, 30.0, 30.0, 0.3, 0.02)
        assertTrue("Gf=$gf", gf > 0.85 && gf < 3.0)
    }

    @Test fun `roof steeper than the figure covers is refused, not read at 45 degrees`() {
        try {
            WindLoadCalculator().calculate(WindLoadInput(basicWindSpeed = 40.0, terrainCategory = TerrainCategory.SUBURBAN,
                buildingHeight = 10.0, buildingWidth = 15.0, buildingDepth = 20.0, roofType = RoofType.GABLED,
                roofSlope = 60.0, numberOfFloors = 2, topographyFactor = 1.0, openingsInWindward = false,
                naturalFrequency = 1.0, dampingRatio = 0.02))
            fail("a 60 degree gable has no row in Figure 27-2 and must not be read at the 45 degree row")
        } catch (e: IllegalArgumentException) {
            assertTrue("names the slope: ${e.message}", e.message!!.contains("60.0"))
        }
    }

    @Test fun `roof Cp states the h over L it was read at, and says when that is the figure's limit`() {
        // h/L = 10/20 = 0.5, inside the figure's rows. theta 15 deg on the h/L 0.5 row is -0.7.
        val inside = WindLoadCalculator().calculate(WindLoadInput(basicWindSpeed = 40.0, terrainCategory = TerrainCategory.SUBURBAN,
            buildingHeight = 10.0, buildingWidth = 15.0, buildingDepth = 20.0, roofType = RoofType.GABLED,
            roofSlope = 15.0, numberOfFloors = 2, topographyFactor = 1.0, openingsInWindward = false,
            naturalFrequency = 1.0, dampingRatio = 0.02))
        assertEquals(
            "Roof Cp = -0.7000, SBC 301 Figure 27-2 most negative at theta = 15.0 deg, h/L = 0.50. Area reduction not applied",
            inside.roofCpBasis
        )
        // h/L = 5/60 = 0.08, below the figure's 0.25 row: read at 0.25, and the line says so.
        val atLimit = WindLoadCalculator().calculate(WindLoadInput(basicWindSpeed = 40.0, terrainCategory = TerrainCategory.SUBURBAN,
            buildingHeight = 5.0, buildingWidth = 15.0, buildingDepth = 60.0, roofType = RoofType.GABLED,
            roofSlope = 15.0, numberOfFloors = 1, topographyFactor = 1.0, openingsInWindward = false,
            naturalFrequency = 1.0, dampingRatio = 0.02))
        assertEquals(
            "Roof Cp = -0.5000, SBC 301 Figure 27-2 most negative at theta = 15.0 deg, h/L = 0.25 (0.08 as entered: h/L is at the limit of the figure's 0.25 to 1.0 rows). Area reduction not applied",
            atLimit.roofCpBasis
        )
    }
}
