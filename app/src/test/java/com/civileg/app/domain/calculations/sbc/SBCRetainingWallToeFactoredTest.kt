package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallInput
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Finding 13 (SBC + ACI twins): toe steel is designed on the FACTORED bearing trapezoid.
 * SBC 304 clause 5.3.8 (printed pp.30-31) factors lateral earth pressure H by 1.6
 * (ACI 318-14 5.3.1(e) identical). Pre-fix the toe moment demand was service-level (x1.0)
 * while the capacity carried phi=0.9: under-designed by the full load factor.
 *
 * Expected value (self-consistent with exposed service pressures):
 *   toeMoment = max(0, maxBP*toe^2/2 - minBP*toe^2/6) * 1.6 - toeSelf * toe^2 / 2
 * The toe's own weight (0.4 x 25 = 10 kN/m2) joins the net moment at SERVICE (1.0) as the
 * relieving side; upward governing = bottom steel (the usual toe case).
 */
class SBCRetainingWallToeFactoredTest {

    private fun input() = RetainingWallInput(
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
        fy = 400.0,
        baseFrictionCoeff = 0.5,
        soilBearingCapacity = 200.0
    )

    @Test
    fun sbcToeMomentIsFactoredBy16() {
        val r = SBCRetainingWall().designRetainingWall(input())
        val expected = maxOf(
            0.0,
            r.maxBearingPressure * 0.5 * 0.5 / 2 - r.minBearingPressure * 0.5 * 0.5 / 6
        ) * 1.6 - 0.4 * 25.0 * 0.5 * 0.5 / 2.0
        assertEquals(expected, r.toeMoment, expected * 0.01)
    }

    @Test
    fun aciToeMomentIsFactoredBy16() {
        val r = ACIRetainingWall().designRetainingWall(input())
        val expected = maxOf(
            0.0,
            r.maxBearingPressure * 0.5 * 0.5 / 2 - r.minBearingPressure * 0.5 * 0.5 / 6
        ) * 1.6 - 0.4 * 25.0 * 0.5 * 0.5 / 2.0
        assertEquals(expected, r.toeMoment, expected * 0.01)
    }
}
