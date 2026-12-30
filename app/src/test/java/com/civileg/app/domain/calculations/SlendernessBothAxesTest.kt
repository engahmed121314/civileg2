package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.SlendernessClassifier.SlendernessAxis
import com.civileg.app.domain.entities.SlendernessClass
import org.junit.Assert.*
import org.junit.Test

/**
 * One column, two ratios, and the axis that governs named.
 *
 * The plain column page formed one ratio, on the smaller side. The number was the governing one, but nothing said
 * which direction it belonged to, and the page and the sheet printed it without an axis. These cases pin the pair
 * and the name, on the rule the advanced column page already runs: lambda = He / t about each direction, one limit
 * for the bracing condition (ECP 203-2025 Table 6-7, braced rectangular 15, unbraced 10).
 *
 * Where those limits come from: read AT NATIVE from the ECP 203-2025 full scan on 28 Dec 2026, not from an upscaled or
 * remembered copy. Table 6-7 prints braced 15 / 12 / 50 and unbraced 10 / 8 / 35 for lambda_t or lambda_b, lambda_D and
 * lambda_i; Table 6-8 prints braced 30 / 25 / 100 and unbraced 23 / 18 / 70. The cells this file pins, 15 and 10, are the
 * first column of Table 6-7.
 */
class SlendernessBothAxesTest {

    @Test
    fun slenderOutOfPlaneOnly_governsY_andReadsSlender() {
        // 300 wide (b, out of plane) x 600 deep (h, in plane), He = 6000 mm, braced.
        // about X: 6000 / 600 = 10.0, short (limit 15). about Y: 6000 / 300 = 20.0, slender.
        val r = SlendernessClassifier.classifyBothAxes(
            hoMm = 6000.0, heInPlaneMm = 6000.0, heOutOfPlaneMm = 6000.0, depthMm = 600.0, widthMm = 300.0, braced = true
        )
        assertTrue(r.assessed)
        assertEquals(10.0, r.aboutX!!.lambda, 1e-9)
        assertEquals(20.0, r.aboutY!!.lambda, 1e-9)
        assertEquals(SlendernessAxis.Y, r.governing)
        assertEquals(20.0, r.lambda, 1e-9)
        assertEquals(SlendernessClass.Slender, r.aboutY!!.slendernessClass)
        assertEquals(SlendernessClass.Short, r.aboutX!!.slendernessClass)
    }

    @Test
    fun bracedInPlaneNothingDeclaredOutOfPlane_verdictChanges() {
        // The case the page could not express. In plane the frame is braced, so Eq 6-33a shortens He: at alphas of 1
        // the factor is 0.7 + 0.05 x (1 + 1) = 0.80, so 6000 mm of clear height becomes 4800 mm - and this case passes
        // 4200 mm directly, a little shorter still, which changes nothing about the verdicts below. On a 600 mm depth
        // that is 7.0 and the column reads SHORT. Out of plane nothing is declared, so He is the member's own 6000 mm on
        // a 300 mm width: 20.0, SLENDER. One ratio on the in-plane direction alone reports the column short; the pair
        // reports it slender about Y and names Y.
        val r = SlendernessClassifier.classifyBothAxes(
            hoMm = 6000.0, heInPlaneMm = 4200.0, heOutOfPlaneMm = 6000.0,
            depthMm = 600.0, widthMm = 300.0, braced = true
        )
        assertEquals(7.0, r.aboutX!!.lambda, 1e-9)
        assertEquals(SlendernessClass.Short, r.aboutX!!.slendernessClass)
        assertEquals(20.0, r.aboutY!!.lambda, 1e-9)
        assertEquals(SlendernessClass.Slender, r.aboutY!!.slendernessClass)
        assertEquals(SlendernessAxis.Y, r.governing)
        assertEquals(20.0, r.lambda, 1e-9)
    }

    @Test
    fun slenderInPlaneOnly_governsX() {
        // 600 wide x 300 deep: the ratio about X is the larger one.
        val r = SlendernessClassifier.classifyBothAxes(
            hoMm = 6000.0, heInPlaneMm = 6000.0, heOutOfPlaneMm = 6000.0, depthMm = 300.0, widthMm = 600.0, braced = true
        )
        assertEquals(20.0, r.aboutX!!.lambda, 1e-9)
        assertEquals(10.0, r.aboutY!!.lambda, 1e-9)
        assertEquals(SlendernessAxis.X, r.governing)
    }

    @Test
    fun squareSection_bothAxesEqual_governsBoth() {
        val r = SlendernessClassifier.classifyBothAxes(
            hoMm = 6000.0, heInPlaneMm = 6000.0, heOutOfPlaneMm = 6000.0, depthMm = 400.0, widthMm = 400.0, braced = true
        )
        assertEquals(SlendernessAxis.BOTH, r.governing)
        assertEquals(15.0, r.lambda, 1e-9)
    }

    @Test
    fun unbracedLimitsAreTheCodes_tenAndTwentyThree() {
        // Unbraced rectangular: short limit 10, upper limit 23. At He 6000: X 10.0 is short at the limit, Y 20.0 is
        // slender and inside the upper limit, so Y governs and the column is not refused.
        val r = SlendernessClassifier.classifyBothAxes(
            hoMm = 6000.0, heInPlaneMm = 6000.0, heOutOfPlaneMm = 6000.0, depthMm = 600.0, widthMm = 300.0, braced = false
        )
        assertEquals(10.0, r.aboutX!!.shortLimit, 1e-9)
        assertEquals(10.0, r.aboutX!!.lambda, 1e-9)
        assertEquals(SlendernessClass.Short, r.aboutX!!.slendernessClass)
        assertEquals(SlendernessClass.Slender, r.aboutY!!.slendernessClass)
        assertEquals(SlendernessAxis.Y, r.governing)
    }

    @Test
    fun circularSection_formsOneRatio_andNamesBoth() {
        val r = SlendernessClassifier.classifyBothAxes(
            hoMm = 6000.0, heInPlaneMm = 6000.0, heOutOfPlaneMm = 6000.0, depthMm = 500.0, widthMm = 500.0, braced = true, circular = true
        )
        assertEquals(SlendernessAxis.BOTH, r.governing)
        assertEquals(r.aboutX!!.lambda, r.aboutY!!.lambda, 1e-12)
        assertEquals(12.0, r.aboutX!!.shortLimit, 1e-9)   // Table 6-7, circular braced
    }

    @Test
    fun noGeometry_noRatioAndNoAxis() {
        val r = SlendernessClassifier.classifyBothAxes(
            hoMm = 0.0, heInPlaneMm = 0.0, heOutOfPlaneMm = 0.0, depthMm = 400.0, widthMm = 300.0, braced = true
        )
        assertFalse(r.assessed)
        assertEquals(SlendernessAxis.NONE, r.governing)
        assertTrue(r.lambda.isNaN())
    }
}
