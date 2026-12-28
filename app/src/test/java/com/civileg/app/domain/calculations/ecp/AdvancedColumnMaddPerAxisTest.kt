package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The additional moment of 6-4-5-2 is added about a slender axis only.
 *
 * Table 6-7's short-column limit is the code's own statement that below it a column has no second-order effect. The
 * engine tested that once for the member - against `H0 / min(width, depth)`, the more slender side - and then added Madd
 * about BOTH axes. So a 400 x 300 column at H0 = 5000 mm braced, slender about its 300 side (lambda 16.7) and not about
 * its 400 side (lambda 12.5), was given Madd about the 400 side too: 31.25 kN.m of design moment the code says does not
 * exist, which enters 6-38's four candidates and can govern the design moment about that axis whenever the entered
 * moment there is small.
 *
 * The two cases below are the pair that matters: one axis gated off with the other still carrying its Madd, and both axes
 * slender so that the gate cannot pass by having switched Madd off altogether.
 */
class AdvancedColumnMaddPerAxisTest {

    private val engine = ECPAdvancedColumn()

    /** Table 6-7's short-column limit for a rectangular section, braced: the number the engine reads, not a literal. */
    private val bracedRectangularLimit =
        EcpColumnRules.slendernessLimits(braced = true, shape = EcpColumnRules.SlendernessShape.RECTANGULAR).shortLimit

    @Test
    fun `the slender axis carries Madd and the short axis carries none`() {
        val axialKn = 1000.0
        val h0 = 5000.0
        val depth = 300.0   // side in the plane of bending about X: lambda = 16.67
        val width = 400.0   // the other side: lambda = 12.5

        assertEquals("the limit under test is Table 6-7's", 15.0, bracedRectangularLimit, 0.0)

        val aboutX = engine.additionalMomentMethod(axialKn, 0.0, 0.0, depth, h0, bracedRectangularLimit)
        val aboutY = engine.additionalMomentMethod(axialKn, 0.0, 0.0, width, h0, bracedRectangularLimit)

        assertEquals("lambda about the 300 side", 16.6667, aboutX.slenderness, 1e-3)
        assertEquals("lambda about the 400 side", 12.5, aboutY.slenderness, 1e-6)

        // delta = lambda^2 t / 2000 = 16.6667^2 x 300 / 2000 = 41.67 mm, Madd = 1000 x 41.67 / 1000 = 41.67 kN.m
        assertEquals("the slender axis keeps its Madd", 41.6667, aboutX.additionalMoment, 0.01)
        assertEquals("the slender axis keeps its delta", 41.6667, aboutX.deflectionMm, 0.01)

        // lambda 12.5 is below the limit of 15, so 6-37's delta does not exist in that direction and neither does 6-36's
        // Madd. It used to read 31.25 mm and 31.25 kN.m here.
        assertEquals("a short axis has no delta", 0.0, aboutY.deflectionMm, 0.0)
        assertEquals("a short axis has no Madd", 0.0, aboutY.additionalMoment, 0.0)
    }

    @Test
    fun `a short axis is governed by M2 or P e_min, never by a Madd it does not have`() {
        val axialKn = 1000.0
        val h0 = 5000.0
        val width = 400.0

        val aboutY = engine.additionalMomentMethod(axialKn, 10.0, 10.0, width, h0, bracedRectangularLimit)

        // e_min = max(0.05 x 400, 20) = 20 mm, so P e_min = 1000 x 20 / 1000 = 20 kN.m, and M2 = 10 kN.m.
        assertEquals("P e_min", 20.0, aboutY.minEccentricityMoment, 1e-6)
        assertEquals("the design moment is P e_min, not M2 plus a Madd that does not exist", 20.0, aboutY.designMoment, 1e-6)
        assertEquals("governed by P e_min", "P e_min", aboutY.governing)
    }

    @Test
    fun `a column slender about both axes keeps both Madd values`() {
        val axialKn = 1000.0
        val h0 = 6000.0
        val side = 300.0   // lambda = 20 about both axes, above the limit of 15

        val aboutX = engine.additionalMomentMethod(axialKn, 0.0, 0.0, side, h0, bracedRectangularLimit)
        val aboutY = engine.additionalMomentMethod(axialKn, 0.0, 0.0, side, h0, bracedRectangularLimit)

        // delta = 20^2 x 300 / 2000 = 60 mm, Madd = 60 kN.m in each direction.
        assertEquals(20.0, aboutX.slenderness, 1e-6)
        assertEquals(60.0, aboutX.additionalMoment, 1e-6)
        assertEquals(60.0, aboutY.additionalMoment, 1e-6)
        assertEquals("the gate did not switch Madd off", "M1 + Madd", aboutX.governing)
    }
}
