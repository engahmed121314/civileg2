package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.RetainingWallInput
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Finding 13 (ECP): toe steel is designed on the FACTORED bearing trapezoid.
 * ECP 203-2025 Eq 3-3 (printed 3-3) factors lateral earth pressure by 1.60; Eq 3-1
 * (printed 3-2) factors live load by 1.60; dead is 1.40, so 1.6 is conservative for
 * every component of the toe moment. Pre-fix the design used the service moment (x1.0)
 * while the report showed x1.4.
 *
 * Expected value: toeMoment = (qAvg + deltaQ/3) * toe^2 / 2 * 1.6 - toeSelf * toe^2 / 2,
 * with qAvg/deltaQ from the service pressures the engine exposes in the result
 * (self-consistent chain). The toe's own weight (baseThickness x 25 kN/m3) now joins the
 * net moment at SERVICE (1.0) as the relieving side; the face the moment designs is the
 * one the net sign picks (upward governing = bottom steel here).
 */
class ECPRetainingWallToeFactoredTest {
    private val wall = ECPRetainingWall()

    @Test
    fun toeMomentIsFactoredBy16() {
        val input = RetainingWallInput(
            wallHeight = 3.0,
            stemBaseThickness = 0.4,
            stemTopThickness = 0.25,
            baseWidth = 2.2,
            baseThickness = 0.4,
            toeLength = 0.5,
            heelLength = 1.3,
            soilDensity = 18.0,
            frictionAngle = 30.0,
            surchargeLoad = 10.0,
            waterTableDepth = 5.0,
            fcu = 25.0,
            fy = 360.0,
            baseFrictionCoeff = 0.5,
            soilBearingCapacity = 200.0
        )
        val r = wall.designRetainingWall(input)
        val qAvg = (r.maxBearingPressure + r.minBearingPressure) / 2.0
        val deltaQ = r.maxBearingPressure - r.minBearingPressure
        val toeSelf = input.baseThickness * 25.0
        val expected = (qAvg + deltaQ / 3.0) * input.toeLength * input.toeLength / 2.0 * 1.6 -
            toeSelf * input.toeLength * input.toeLength / 2.0
        assertEquals(expected, r.toeMoment, expected * 0.01)
    }
}
