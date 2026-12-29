package com.civileg.app.domain.calculations.column

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The section geometry, pinned to the closed forms. Every expected number here is the arithmetic of the shape itself:
 * a T is a flange plus a web, an L is a foot plus a stem, and a rounded rectangle is a rectangle less four corner
 * pieces. Each was also checked against an independent numerical integration of the same outline, which is what makes
 * these numbers evidence and not a restatement of the code.
 */
class ColumnSectionGeometryTest {

    @Test fun `a 700 x 250 T with a 100 mm flange has the area, centroid and second moments of its two rectangles`() {
        val g = ColumnSectionGeometry.tee(
            flangeWidthMm = 700.0, flangeThicknessMm = 100.0, webWidthMm = 250.0, webDepthMm = 150.0
        )
        assertEquals(107500.0, g.areaMm2, 1e-6)
        // The centroid sits on the web's centre line, and its height is the area-weighted mean of the two parts.
        assertEquals(350.0, g.centroidXMm, 1e-9)
        assertEquals(156.3953488, g.centroidYMm, 1e-6)
        assertEquals(510186531.0, g.ixMm4, 1.0)
        assertEquals(3053645833.3, g.iyMm4, 1.0)
        // The web's bottom face governs a moment about x, not the flange's top: 3.26e6 against 5.45e6 mm3. A T's
        // centroid sits up in the flange, so the fibre furthest from it is the web's tip.
        assertEquals(5450439.96, g.sxTopMm3, 0.01)
        assertEquals(3262159.23, g.sxBottomMm3, 0.01)
        assertEquals(1900.0, g.perimeterMm, 1e-9)
        assertEquals(68.89, g.rxMm, 0.01)
        assertEquals(168.54, g.ryMm, 0.01)
    }

    @Test fun `the equal-area square is not the T, in either second moment`() {
        val g = ColumnSectionGeometry.tee(700.0, 100.0, 250.0, 150.0)
        val side = sqrt(g.areaMm2)
        val squareIx = side.pow(4) / 12.0
        val squareIy = squareIx
        // The square overstates Ix by 89 per cent and understates Iy by 68: the substitution is not conservative, it
        // is a different section that bends the wrong way in one direction and the other way in the other.
        assertEquals(9.63e8, squareIx, 1e6)
        assertTrue("the square's Ix is above the T's: " + squareIx + " vs " + g.ixMm4, squareIx > g.ixMm4)
        assertTrue("the square's Iy is below the T's: " + squareIy + " vs " + g.iyMm4, squareIy < g.iyMm4)
        assertEquals(0.683, 1.0 - squareIy / g.iyMm4, 0.002)
    }

    @Test fun `a 250 x 500 L 100 mm thick has its centroid off both mid-lines`() {
        val g = ColumnSectionGeometry.ell(legWidthMm = 250.0, legDepthMm = 500.0, thicknessMm = 100.0)
        assertEquals(65000.0, g.areaMm2, 1e-6)
        assertEquals(78.8461538, g.centroidXMm, 1e-6)
        assertEquals(203.8461538, g.centroidYMm, 1e-6)
        assertEquals(1515705128.2, g.ixMm4, 1.0)
        assertEquals(250080128.2, g.iyMm4, 1.0)
        // Perimeter, walked round the six edges: 250 + 100 + 150 + 400 + 100 + 500 = 1500 mm. For a rectilinear L that
        // is also the two outer faces plus the two leg ends, 2 (250 + 500). The pin here read 1400, which is not the
        // perimeter of this shape at all: the arithmetic was wrong and the geometry was right, so the number is
        // corrected and nothing else in the case moves.
        assertEquals(1500.0, g.perimeterMm, 1e-9)
        // The four fibres are not equal, and the modulus about x differs by 45 per cent between the two faces a
        // moment about x reaches: 5.12e6 at the top against 7.44e6 at the bottom, and the top governs.
        assertEquals(203.8461538, g.bottomFibreMm, 1e-6)
        assertEquals(296.1538462, g.topFibreMm, 1e-6)
        assertEquals(5117965.37, g.sxTopMm3, 0.01)
        assertEquals(7435534.59, g.sxBottomMm3, 0.01)
        assertTrue(g.sxTopMm3 < g.sxBottomMm3)
    }

    @Test fun `an 800 x 400 rounded rectangle is the rectangle less four corner pieces`() {
        val g = ColumnSectionGeometry.roundedRectangle(widthMm = 800.0, depthMm = 400.0, radiusMm = 50.0)
        val corner = 50.0 * 50.0 * (1.0 - PI / 4.0)
        assertEquals(320000.0 - 4.0 * corner, g.areaMm2, 1e-6)
        assertEquals(317853.981634, g.areaMm2, 1e-6)
        assertEquals(4189956658.6, g.ixMm4, 0.1)
        assertEquals(16742021488.7, g.iyMm4, 0.1)
        assertEquals(2.0 * 1200.0 - 8.0 * 50.0 + 2.0 * PI * 50.0, g.perimeterMm, 1e-9)
        // Symmetric about both axes, so the centroid is the middle of each and the fibres are halves.
        assertEquals(400.0, g.centroidXMm, 1e-9)
        assertEquals(200.0, g.centroidYMm, 1e-9)
        // The rounding removes area from the corners, which is where the second moment about y comes from: 16.742e9
        // against the plain rectangle's 17.067e9.
        assertEquals(17.0667e9, 400.0 * 800.0.pow(3) / 12.0, 1e5)
        assertTrue(g.iyMm4 < 400.0 * 800.0.pow(3) / 12.0)
    }

    @Test fun `a 400 mm circle has equal second moments and a radius of gyration of D over four`() {
        val g = ColumnSectionGeometry.circle(400.0)
        assertEquals(125663.706144, g.areaMm2, 1e-6)
        assertEquals(1256637061.4, g.ixMm4, 1.0)
        assertEquals(g.ixMm4, g.iyMm4, 1e-9)
        assertEquals(100.0, g.rxMm, 1e-9)
        assertEquals(100.0, g.ryMm, 1e-9)
        assertEquals(1256.637061, g.perimeterMm, 1e-6)
        assertEquals(400.0, g.widthMm, 1e-9)
        assertEquals(400.0, g.depthMm, 1e-9)
    }

    @Test fun `a section whose dimensions do not describe a section is refused with the reason`() {
        val webWide = runCatching { ColumnSectionGeometry.tee(300.0, 100.0, 400.0, 200.0) }.exceptionOrNull()
        assertTrue(webWide is IllegalArgumentException)
        assertTrue(webWide!!.message!!.contains("not a T section"))

        val noLeg = runCatching { ColumnSectionGeometry.ell(250.0, 500.0, 250.0) }.exceptionOrNull()
        assertTrue(noLeg is IllegalArgumentException)
        assertTrue(noLeg!!.message!!.contains("not an L section"))

        // A radius of exactly half the smaller side is a stadium and is a section, so the case has to go past it: 250 mm
        // on a 400 mm deep section.
        val bigRadius = runCatching { ColumnSectionGeometry.roundedRectangle(800.0, 400.0, 250.0) }.exceptionOrNull()
        assertTrue(bigRadius is IllegalArgumentException)
        assertTrue(bigRadius!!.message!!.contains("largest radius it can take"))

        val negative = runCatching { ColumnSectionGeometry.rectangle(-300.0, 300.0) }.exceptionOrNull()
        assertTrue(negative is IllegalArgumentException)
        assertTrue(negative!!.message!!.contains("positive length"))

        val zero = runCatching { ColumnSectionGeometry.circle(0.0) }.exceptionOrNull()
        assertTrue(zero is IllegalArgumentException)
    }

    @Test
    fun `the outline of every straight-sided shape is the same section as its numbers`() {
        // The outline is what the placement puts bars on and what the capacity clips, so it has to be the section the
        // geometry's own numbers describe - not a second set of numbers that happens to be plausible. The shoelace
        // integrals of the vertices are computed independently of the composite-of-parts arithmetic above, so this
        // disagrees with it if either is wrong.
        val shapes = listOf(
            "rectangle 800 x 400" to ColumnSectionGeometry.rectangle(800.0, 400.0),
            "T 700 flange, 100 thick, 250 web, 400 deep" to ColumnSectionGeometry.tee(700.0, 100.0, 250.0, 400.0),
            "L 250 x 500, 100 thick" to ColumnSectionGeometry.ell(250.0, 500.0, 100.0)
        )
        for ((label, g) in shapes) {
            val outline = g.outline ?: error("$label has no outline")
            assertEquals("$label: the polygon's area", g.areaMm2, outline.areaMm2, 1e-6)
            assertEquals("$label: the polygon's centroid x", g.centroidXMm, outline.centroidMm.first, 1e-6)
            assertEquals("$label: the polygon's centroid y", g.centroidYMm, outline.centroidMm.second, 1e-6)
            assertEquals("$label: the polygon's perimeter", g.perimeterMm, outline.perimeterMm, 1e-6)
        }
    }

    @Test
    fun `a curved section has no outline, and says so by being null rather than by approximating`() {
        // A polygon of a circle or of a rounded rectangle is an approximation, and the placement and the capacity would
        // then have to agree with the approximation instead of with the section. Those two shapes get their boundary
        // from the model that owns them.
        assertNull("a circle has no polygon outline", ColumnSectionGeometry.circle(400.0).outline)
        assertNull("a rounded rectangle has no polygon outline", ColumnSectionGeometry.roundedRectangle(800.0, 400.0, 50.0).outline)
    }

    @Test
    fun `the corners a bar can sit on and the ones it cannot are told apart by the turn`() {
        // A bar can sit on a convex corner and cannot sit on a re-entrant one: at a re-entrant corner the concrete is on
        // the wrong side of the vertex, so the placement has to leave it clear. The sign of the turn is what tells the
        // two apart, and it is exact for these shapes - no tolerance, because the vertices are on the section's own axes.
        val rectangle = ColumnSectionGeometry.rectangle(800.0, 400.0).outline!!
        assertEquals("a rectangle turns outward at all four", 4, rectangle.convexCornerIndices.size)
        assertEquals("and inward nowhere", 0, rectangle.reEntrantCornerIndices.size)

        val tee = ColumnSectionGeometry.tee(700.0, 100.0, 250.0, 400.0).outline!!
        assertEquals("a T turns outward at six vertices", 6, tee.convexCornerIndices.size)
        // The two at the flange/web junction: (webRight, webDepth) and (webLeft, webDepth).
        assertEquals("and inward at the two junction vertices", 2, tee.reEntrantCornerIndices.size)
        assertEquals(listOf(2, 7), tee.reEntrantCornerIndices)

        val ell = ColumnSectionGeometry.ell(250.0, 500.0, 100.0).outline!!
        assertEquals("an L turns outward at five vertices", 5, ell.convexCornerIndices.size)
        assertEquals("and inward at its inner corner", 1, ell.reEntrantCornerIndices.size)
        assertEquals(listOf(3), ell.reEntrantCornerIndices)
    }
}
