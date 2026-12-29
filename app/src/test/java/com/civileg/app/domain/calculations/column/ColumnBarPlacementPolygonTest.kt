package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Bars on a section whose boundary is a polygon: a T and an L.
 *
 * These two shapes are why the placement exists. Until now every engine behind the column page stood a T or an L in for
 * a square of side sqrt(Ag), and the bars went round the square's perimeter - which is not the section's perimeter, has
 * corners the section does not have, and misses the re-entrant corner the section does have. What is pinned here is the
 * placement on the section's own boundary: one bar on every convex corner, none on a re-entrant one, the rest spread
 * between the corners, every bar the same edge distance from the faces, and no two of them closer than the least centre
 * spacing a column's bars may have.
 *
 * The numbers in the comments are worked by hand from the geometry, not read back off the code.
 */
class ColumnBarPlacementPolygonTest {

    private val cover = 40.0
    private val tie = 10.0
    private val bar = 25.0
    private val inset = cover + tie + bar / 2.0 // 62.5 mm from the faces to the bar centre
    private val leastCentre = bar + maxOf(1.5 * bar, 40.0) // 25 + max(37.5, 40) = 65 mm centre to centre

    /** 700 wide, 250 thick flange, 350 wide web, 400 deep below the flange, so 650 deep overall. */
    private val tee = ColumnSectionGeometry.tee(700.0, 250.0, 350.0, 400.0)

    /** 400 x 600 with 300 mm legs. */
    private val ell = ColumnSectionGeometry.ell(400.0, 600.0, 300.0)

    private fun place(g: ColumnSectionGeometry, count: Int) =
        ColumnBarPlacement.polygon(g.outline!!.pointsMm, cover, tie, bar, count)

    private fun distanceToBoundary(points: List<Pair<Double, Double>>, p: Pair<Double, Double>): Double {
        var best = Double.MAX_VALUE
        for (i in points.indices) {
            val (x0, y0) = points[i]
            val (x1, y1) = points[(i + 1) % points.size]
            val dx = x1 - x0
            val dy = y1 - y0
            val len2 = dx * dx + dy * dy
            val t = if (len2 <= 0.0) 0.0 else (((p.first - x0) * dx + (p.second - y0) * dy) / len2).coerceIn(0.0, 1.0)
            val d = hypot(p.first - (x0 + t * dx), p.second - (y0 + t * dy))
            if (d < best) best = d
        }
        return best
    }

    /**
     * The point a re-entrant corner's two offset edges meet at, worked from the vertex and its two inward normals:
     * v + inset * (n1 + n2), which is the mitre point for a right-angled corner. A bar must not sit here: the concrete
     * is on the wrong side of the vertex and the bars either side of it stay clear by the same edge distance.
     */
    private fun reEntrantMitre(points: List<Pair<Double, Double>>, index: Int): Pair<Double, Double> {
        val n = points.size
        val (vx, vy) = points[index]
        val (px, py) = points[(index - 1 + n) % n]
        val (nx2, ny2) = points[(index + 1) % n]
        fun inward(fromX: Double, fromY: Double, toX: Double, toY: Double): Pair<Double, Double> {
            val dx = toX - fromX
            val dy = toY - fromY
            val len = hypot(dx, dy)
            return (-dy / len) to (dx / len) // the left normal, inward for a counter-clockwise outline
        }
        val n1 = inward(px, py, vx, vy)
        val n2 = inward(vx, vy, nx2, ny2)
        return (vx + inset * (n1.first + n2.first)) to (vy + inset * (n1.second + n2.second))
    }

    @Test
    fun `the two sections carry the outline their dimensions describe`() {
        // T: flange 700 x 250 = 175 000 mm2, web 350 x 400 = 140 000 mm2, 315 000 mm2 together.
        // Centroid y = (175 000 x 525 + 140 000 x 200) / 315 000 = 380.5556 mm; x is on the axis, 350 mm.
        // Perimeter = 350 + 400 + 175 + 250 + 700 + 250 + 175 + 400 = 2 700 mm.
        val t = tee.outline!!
        assertEquals(315000.0, t.areaMm2, 1e-6)
        assertEquals(350.0, t.centroidMm.first, 1e-6)
        assertEquals(380.555555, t.centroidMm.second, 1e-5)
        assertEquals(2700.0, t.perimeterMm, 1e-6)
        assertEquals(6, t.convexCornerIndices.size)
        assertEquals(2, t.reEntrantCornerIndices.size)

        // L: 400 x 300 = 120 000 mm2 plus 300 x 300 = 90 000 mm2, 210 000 mm2 together.
        // Centroid x = (120 000 x 200 + 90 000 x 150) / 210 000 = 178.5714 mm, y = (120 000 x 150 + 90 000 x 450) /
        // 210 000 = 278.5714 mm. Perimeter = 400 + 300 + 100 + 300 + 300 + 600 = 2 000 mm, which is also 2 (W + D)
        // for an L, the two outer faces plus the two leg ends: 2 (400 + 600).
        val l = ell.outline!!
        assertEquals(210000.0, l.areaMm2, 1e-6)
        assertEquals(178.571428, l.centroidMm.first, 1e-5)
        assertEquals(278.571428, l.centroidMm.second, 1e-5)
        assertEquals(2000.0, l.perimeterMm, 1e-6)
        assertEquals(5, l.convexCornerIndices.size)
        assertEquals(1, l.reEntrantCornerIndices.size)
    }

    @Test
    fun `a T puts a bar on each convex corner, none on a re-entrant one, and no bar nearer the boundary than the inset`() {
        val outline = tee.outline!!
        val points = outline.pointsMm
        val p = place(tee, 12)
        assertTrue("12 bars on a T: ${p.reason}", p.placed)
        val bars = p.points!!
        assertEquals(12, bars.size)
        assertEquals(12, bars.distinct().size)

        // One bar per convex corner, at the mitre point inset * sqrt(2) = 88.39 mm from the vertex of a right angle.
        for (i in outline.convexCornerIndices) {
            val (vx, vy) = points[i]
            val atCorner = bars.filter { abs(hypot(it.first - vx, it.second - vy) - inset * sqrt(2.0)) < 1e-6 }
            assertEquals("corner $i at ($vx, $vy) holds one bar", 1, atCorner.size)
        }
        // No bar on a re-entrant corner.
        for (i in outline.reEntrantCornerIndices) {
            val mitre = reEntrantMitre(points, i)
            assertFalse(
                "no bar sits on the re-entrant corner at index $i",
                bars.any { hypot(it.first - mitre.first, it.second - mitre.second) < 1e-6 }
            )
        }
        // The edge distance is a floor, not an equality. Every bar is at least `inset` from the boundary, and a bar is
        // exactly `inset` from it wherever the nearest boundary is one of the two faces it was offset from. Beside a
        // re-entrant corner those are two different statements: the bar at (462.5, 445.83) is 62.5 mm from the line of
        // the web's right face, but that face ends at the corner (525, 400), so the nearest point on the boundary is
        // the corner itself - hypot(62.5, 45.83) = 77.5 mm. The bar sits further out than the inset there, which is the
        // safe direction, and what sets its distance is the corner rather than the faces. A rule that demanded the
        // same distance in every direction would be measuring the bar against a face that is not beside it.
        for (b in bars) {
            val d = distanceToBoundary(points, b)
            assertTrue(
                "bar at $b is $d mm from the boundary, under the $inset mm edge distance",
                d >= inset - 1e-6
            )
            val cornerSetsTheDistance = outline.reEntrantCornerIndices.any { i ->
                val (cx, cy) = points[i]
                abs(hypot(b.first - cx, b.second - cy) - d) < 1e-6
            }
            if (!cornerSetsTheDistance) {
                assertEquals("bar at $b is $inset mm from the faces", inset, d, 1e-6)
            }
        }
        for (i in bars.indices) for (j in i + 1 until bars.size) {
            val d = hypot(bars[i].first - bars[j].first, bars[i].second - bars[j].second)
            assertTrue("bars $i and $j are $d mm apart, under the $leastCentre mm least centre spacing", d >= leastCentre - 1e-6)
        }
    }

    @Test
    fun `an L places a bar on each of its five convex corners and none on its re-entrant one`() {
        val outline = ell.outline!!
        val points = outline.pointsMm
        val p = place(ell, 8)
        assertTrue("8 bars on an L: ${p.reason}", p.placed)
        val bars = p.points!!
        assertEquals(8, bars.size)
        assertEquals(8, bars.distinct().size)

        for (i in outline.convexCornerIndices) {
            val (vx, vy) = points[i]
            val atCorner = bars.filter { abs(hypot(it.first - vx, it.second - vy) - inset * sqrt(2.0)) < 1e-6 }
            assertEquals("corner $i at ($vx, $vy) holds one bar", 1, atCorner.size)
        }
        for (i in outline.reEntrantCornerIndices) {
            val mitre = reEntrantMitre(points, i)
            assertFalse(
                "no bar sits on the re-entrant corner at index $i",
                bars.any { hypot(it.first - mitre.first, it.second - mitre.second) < 1e-6 }
            )
        }
        // Here every bar does sit exactly the inset from the boundary, because no bar on this L has a re-entrant corner
        // for its nearest boundary point. That is a property of this count on this shape, not the general rule: the T's
        // case above carries the rule, which is a floor, and shows where the corner sets the distance instead.
        for (b in bars) {
            assertEquals("bar at $b is $inset mm from the faces", inset, distanceToBoundary(points, b), 1e-6)
        }
        for (i in bars.indices) for (j in i + 1 until bars.size) {
            val d = hypot(bars[i].first - bars[j].first, bars[i].second - bars[j].second)
            assertTrue("bars $i and $j are $d mm apart, under the $leastCentre mm least centre spacing", d >= leastCentre - 1e-6)
        }
    }

    @Test
    fun `a count below the number of convex corners is refused and says how many the section needs`() {
        val p = place(tee, 5)
        assertFalse(p.placed)
        val reason = p.reason!!
        assertNotNull(reason)
        assertTrue("the refusal names the six corners: $reason", reason.contains("6"))
        assertTrue("the refusal names the count given: $reason", reason.contains("5"))
    }

    @Test
    fun `more bars than the boundary can hold at the least centre spacing is refused, not squeezed in`() {
        // The T's runs of offset boundary between its six corners are 225, 575, 125, 575, 125 and 575 mm long, which
        // hold floor(L / 65) - 1 bars each between their corner bars: 2, 7, 0, 7, 0 and 7, so 23 places in all. The six
        // corner bars are not part of that count, so the boundary holds 29 bars and 40 cannot be placed; the refusal has
        // to say so rather than put two bars on one spot.
        val p = place(tee, 40)
        assertFalse(p.placed)
        val reason = p.reason!!
        assertTrue("the refusal is about the boundary's capacity: $reason", reason.contains("do not fit"))
    }

    @Test
    fun `a flange thinner than twice the edge distance is refused as collapsed`() {
        // 100 mm flange, 62.5 mm edge distance: the boundary the bars would sit on has no room inside the flange.
        val thin = ColumnSectionGeometry.tee(700.0, 100.0, 350.0, 400.0)
        val p = ColumnBarPlacement.polygon(thin.outline!!.pointsMm, cover, tie, bar, 12)
        assertFalse(p.placed)
        val reason = p.reason!!
        assertTrue("the refusal says the boundary collapsed: $reason", reason.contains("collapsed"))
    }
}
