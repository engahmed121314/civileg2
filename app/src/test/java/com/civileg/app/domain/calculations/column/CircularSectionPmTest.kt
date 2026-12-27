package com.civileg.app.domain.calculations.column

import kotlin.math.PI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The circular interaction model, pinned to a hand case: D400, 8 bars of 16 mm, 58 mm cover to the bar centre, a
 * concrete stress of 0.85 x 30 N/mm2, steel at 420 N/mm2 with a modulus of 200000, an ultimate strain of 0.003 and
 * beta1 0.85. The four expected points were computed independently of this file, from the segment's own area and
 * centroid, and the segment expressions were checked against a numerical integration of the circle at every depth from
 * 20 mm to the full diameter, including the depths past the radius where the old model took the whole circle.
 */
class CircularSectionPmTest {

    private val diameter = 400.0
    private val bars = CircularSectionPm.ringBars(
        diameterMm = diameter, barCount = 8, coverToBarCentreMm = 58.0, barDiameterMm = 16.0
    )

    private fun at(c: Double) = CircularSectionPm.point(
        diameterMm = diameter,
        bars = bars,
        concreteStressMpa = 0.85 * 30.0,
        steelStressMpa = 420.0,
        steelModulusMpa = 200000.0,
        ultimateConcreteStrain = 0.003,
        beta1 = 0.85,
        neutralAxisMm = c
    )

    @Test fun `eight bars sit on a 142 mm ring, one at each 45 degrees from the horizontal`() {
        assertEquals(8, bars.size)
        // Ring radius = 200 - 58 = 142. sin 45 = 0.7071, so the bars at 45, 135, 225 and 315 degrees are at +-100.41.
        assertEquals(0.0, bars[0].yMm, 1e-9)
        assertEquals(100.409, bars[1].yMm, 1e-3)
        assertEquals(142.0, bars[2].yMm, 1e-9)
        assertEquals(100.409, bars[3].yMm, 1e-3)
        assertEquals(0.0, bars[4].yMm, 1e-9)
        assertEquals(-142.0, bars[6].yMm, 1e-9)
        assertEquals(PI * 16 * 16 / 4, bars[0].areaMm2, 1e-9)
    }

    @Test fun `a shallow block is a circular segment, not the whole circle`() {
        // c = 100 gives a block 85 mm deep: 19510 mm2 of concrete, against the 125664 the whole circle would give.
        val p = at(100.0)
        assertEquals(19510.16, p.compressionAreaMm2, 0.01)
        assertEquals(126.93, p.axialKn, 0.05)
        assertEquals(110.72, p.momentKnM, 0.05)
        assertEquals(-0.00726, p.extremeTensionStrain, 1e-5)
    }

    @Test fun `the balanced point carries the moment a circle of this steel can carry`() {
        val p = at(200.0)
        assertEquals(50877.01, p.compressionAreaMm2, 0.01)
        assertEquals(1297.36, p.axialKn, 0.05)
        assertEquals(179.74, p.momentKnM, 0.05)
        // The extreme bar reaches about -epsilon_y at this depth: 420 / 200000 = 0.0021.
        assertEquals(-0.00213, p.extremeTensionStrain, 1e-5)
    }

    @Test fun `a deep block past the radius still takes the segment, and the whole section at full depth`() {
        val deep = at(400.0)
        assertEquals(113843.75, deep.compressionAreaMm2, 0.01)
        assertEquals(3354.56, deep.axialKn, 0.05)
        assertEquals(69.97, deep.momentKnM, 0.05)
        // The extreme bar is in compression at this depth, which is the fact the old two-branch model could not express.
        assertTrue(deep.extremeTensionStrain > 0.0)
        // At a block the full diameter deep the segment is the circle: pi R^2 = 125663.71 mm2, centroid at the centre.
        val full = at(500.0)
        assertEquals(PI * 200.0 * 200.0, full.compressionAreaMm2, 0.01)
        assertTrue(full.momentKnM < deep.momentKnM)
    }

    @Test fun `a section in tension carries a negative axial load and the moment still forms`() {
        val p = at(50.0)
        assertTrue(p.axialKn < 0.0)
        assertEquals(-428.14, p.axialKn, 0.05)
        assertEquals(41.09, p.momentKnM, 0.05)
        assertEquals(-0.01752, p.extremeTensionStrain, 1e-5)
    }

    @Test fun `the capacity at an axial load is the upper branch of the diagram, and nothing at a load it never reaches`() {
        // The same D400 section, with the resistance factor taken as 1 so the interpolation itself is what is measured.
        // The expected numbers were computed independently: the diagram sampled at the forty depths of depthLadder and
        // interpolated where it crosses each axial load.
        fun capacity(pKn: Double, phi: (Double) -> Double = { 1.0 }) = CircularSectionPm.momentAtAxial(
            diameterMm = diameter,
            bars = bars,
            concreteStressMpa = 0.85 * 30.0,
            steelStressMpa = 420.0,
            steelModulusMpa = 200000.0,
            ultimateConcreteStrain = 0.003,
            beta1 = 0.85,
            axialKn = pKn,
            resistanceFactor = phi
        )
        assertEquals(95.86, capacity(0.0).designMomentKnM, 0.05)
        assertEquals(144.12, capacity(500.0).designMomentKnM, 0.05)
        assertEquals(173.92, capacity(1000.0).designMomentKnM, 0.05)
        assertEquals(178.57, capacity(1500.0).designMomentKnM, 0.05)
        assertEquals(148.33, capacity(2500.0).designMomentKnM, 0.05)
        // The peak is not at the largest load: the section carries its largest moment around 1500 kN and less at 2500.
        assertTrue(capacity(1500.0).designMomentKnM > capacity(2500.0).designMomentKnM)

        // A factor of 0.65 on every point scales the capacity by 0.65 and nothing else.
        assertEquals(173.92 * 0.65, capacity(1000.0) { 0.65 }.designMomentKnM, 0.05)

        // Above the largest axial load the section reaches there is no moment to report, and the reason names the load.
        val above = capacity(4000.0)
        assertTrue(!above.formed)
        assertTrue(above.reason!!.contains("does not reach"))
        assertTrue(above.reason!!.contains("3880"))
    }

    @Test fun `a ring that does not fit the section, or a neutral axis of nothing, is refused`() {
        val tooMuchCover = runCatching {
            CircularSectionPm.ringBars(400.0, 8, 200.0, 16.0)
        }.exceptionOrNull()
        assertTrue(tooMuchCover is IllegalArgumentException)
        assertTrue(tooMuchCover!!.message!!.contains("no room inside"))

        val zeroAxis = runCatching { at(0.0) }.exceptionOrNull()
        assertTrue(zeroAxis is IllegalArgumentException)
        assertTrue(zeroAxis!!.message!!.contains("neutral axis depth must be positive"))
    }
}
