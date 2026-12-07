package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ECPCombinedFootingTest {

    private lateinit var engine: ECPCombinedFooting

    @Before
    fun setUp() {
        engine = ECPCombinedFooting()
    }

    @Test
    fun testCombinedFooting_goldenVector() {
        val result = engine.design(
            p1 = 500.0,
            p2 = 600.0,
            col1Width = 300.0,
            col1Depth = 300.0,
            col2Width = 300.0,
            col2Depth = 300.0,
            distanceBetweenColumns = 4000.0, // mm
            soilBearingCapacity = 200.0,     // kN/m^2
            footingThickness = 800.0,        // mm
            fcu = 30.0,                      // MPa
            fy = 400.0                       // MPa
        )

        assertNotNull(result)
        assertTrue(result.footingLength > 0.0)
        assertTrue(result.footingWidth > 0.0)
        assertTrue(result.longBottomAs > 0.0)
        assertTrue(result.oneWayShearSafe)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testNegativeSoilPressure_rejectedByInputGuard() {
        engine.design(
            p1 = 500.0,
            p2 = 600.0,
            col1Width = 300.0,
            col1Depth = 300.0,
            col2Width = 300.0,
            col2Depth = 300.0,
            distanceBetweenColumns = 4000.0,
            soilBearingCapacity = -150.0,
            footingThickness = 500.0,
            fcu = 25.0,
            fy = 400.0
        )
    }

    @Test
    fun testDevelopmentLength_Eq466_and_the_40phi_floor_on_the_same_bar() {
        // ECP 203 4-2-5-1: Eq 4-66 with Eq 4-67's fbu = 0.30*sqrt(fcu/1.5).
        // db 16, fy 400, fcu 25: fbu = 0.30*sqrt(25/1.5) = 1.2247 MPa;
        // Ld = 1.00*0.75*1.00*(400/1.15)/(4*1.2247)*16 = 851.996 mm, which is above the item (c)
        // minimum for a deformed bar, max(40*16, 300) = 640 mm.
        assertEquals(852.0, engine.calculateDevelopmentLength(fy = 400.0, dia = 16.0, fcu = 25.0), 0.5)

        // The same bar at fy 240 gives 511.198 mm from the formula, so the length returned is the
        // item (c) minimum for that bar, 640 mm, and not a flat 300 mm.
        assertEquals(640.0, engine.calculateDevelopmentLength(fy = 240.0, dia = 16.0, fcu = 25.0), 1e-9)
    }
}
