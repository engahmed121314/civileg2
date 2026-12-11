package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The input page draws its section and elevation from these three functions, so what they promise is what
 * the engineer sees while typing. Each case below is a property the drawing depends on rather than a
 * snapshot of a number: a bar row that leaves the stirrup, a section that overflows its card, or a
 * dimension chain that does not reach the end of the beam are all drawing lies, not cosmetic bugs.
 */
class BeamSketchLayoutTest {

    @Test
    fun `one bar sits at the centre of the usable width`() {
        val centres = BeamSketchLayout.barCentres(left = 20f, usableWidth = 100f, barRadius = 6f, count = 1)
        assertEquals(listOf(70f), centres)
    }

    @Test
    fun `no bars is no centres`() {
        assertTrue(BeamSketchLayout.barCentres(0f, 100f, 6f, 0).isEmpty())
        assertTrue(BeamSketchLayout.barCentres(0f, 100f, 6f, -3).isEmpty())
    }

    @Test
    fun `a row spans the usable width and never crosses it`() {
        val left = 30f
        val usable = 200f
        val radius = 7f
        val count = 5
        val centres = BeamSketchLayout.barCentres(left, usable, radius, count)

        assertEquals(count, centres.size)
        // The outer bar surfaces touch the edges of the usable width, not the centreline of the edge.
        assertEquals(left + radius, centres.first(), 1e-3f)
        assertEquals(left + usable - radius, centres.last(), 1e-3f)
        // Equal clear spacing between neighbours, and symmetric about the centre of the width.
        val gaps = centres.zipWithNext { a, b -> b - a }
        gaps.forEach { assertEquals(gaps.first(), it, 1e-3f) }
        assertEquals(left + usable / 2f, (centres.first() + centres.last()) / 2f, 1e-3f)
        // Inside the usable width at both ends, which is where the stirrup is.
        assertTrue(centres.all { it >= left && it <= left + usable })
    }

    @Test
    fun `a width too narrow for two bar radii still yields the centre`() {
        val centres = BeamSketchLayout.barCentres(0f, 4f, 5f, 4)
        assertEquals(1, centres.size)
        assertEquals(2f, centres.first(), 1e-3f)
    }

    @Test
    fun `the scale takes the dimension that binds`() {
        // A 250 x 600 section in a 300 x 200 box is limited by the depth: 200 / 600.
        assertEquals(200f / 600f, BeamSketchLayout.scaleToFit(300f, 200f, 250.0, 600.0), 1e-6f)
        // A 3000 x 400 member in the same box is limited by the length: 300 / 3000.
        assertEquals(300f / 3000f, BeamSketchLayout.scaleToFit(300f, 200f, 3000.0, 400.0), 1e-6f)
    }

    @Test
    fun `a degenerate box or member draws nothing`() {
        assertEquals(0f, BeamSketchLayout.scaleToFit(0f, 200f, 250.0, 600.0), 0f)
        assertEquals(0f, BeamSketchLayout.scaleToFit(300f, 200f, 0.0, 600.0), 0f)
        assertEquals(0f, BeamSketchLayout.scaleToFit(300f, 200f, Double.NaN, 600.0), 0f)
    }

    @Test
    fun `the chain breaks where the zone lengths say and still reaches both ends`() {
        // The reference tool's own numbers: 1537 / 3075 / 1537 along a beam drawn 615 px wide.
        val breaks = BeamSketchLayout.chainBreaks(0f, 615f, listOf(1537.0, 3075.0, 1537.0))
        assertEquals(4, breaks.size)
        assertEquals(0f, breaks.first(), 0f)
        assertEquals(615f, breaks.last(), 0f)
        assertEquals(1537.0 / 6149.0 * 615.0, breaks[1].toDouble(), 1e-3)
        assertEquals(4612.0 / 6149.0 * 615.0, breaks[2].toDouble(), 1e-3)
        // Monotone, so no segment is drawn backwards.
        assertTrue(breaks.zipWithNext().all { (a, b) -> b > a })
    }

    @Test
    fun `no zones is one overall dimension`() {
        assertEquals(listOf(10f, 410f), BeamSketchLayout.chainBreaks(10f, 410f, emptyList()))
        assertEquals(listOf(10f, 410f), BeamSketchLayout.chainBreaks(10f, 410f, listOf(0.0, -5.0)))
    }

    @Test
    fun `a zero weight does not create a zero length segment at the wrong place`() {
        // A zone the engine did not fill is weight 0: the chain must not put a break in the middle for it.
        val breaks = BeamSketchLayout.chainBreaks(0f, 100f, listOf(0.0, 50.0, 50.0))
        assertEquals(4, breaks.size)
        assertEquals(0f, breaks[0], 0f)
        assertEquals(0f, breaks[1], 0f)
        assertEquals(50f, breaks[2], 1e-3f)
        assertEquals(100f, breaks[3], 0f)
    }
}
