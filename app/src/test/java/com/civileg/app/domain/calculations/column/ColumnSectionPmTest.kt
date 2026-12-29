package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The P-M diagram of a section that is not a rectangle, against numbers worked out by hand from the section, not read
 * off the code.
 *
 * The hand numbers below are derived here, in the comments, from ECP 203-2025 4-2-1-1-1 item 9 (a = 0.8 c at
 * 0.67 fcu / gamma_c) and the section's own composite arithmetic. Two of them are the ones that matter most: the pure
 * axial capacity and the pure-tension end, because both are closed forms that can be checked without the bar layout.
 * The two branch capacities are pinned as regression values - their job is to fail if the diagram is ever collapsed back
 * to one curve, and they are asserted at two axial loads so that a single-valuing regression cannot pass on one.
 */
class ColumnSectionPmTest {

    private val cover = 40.0
    private val tie = 10.0
    private val bar = 25.0
    private val tee = ColumnSectionGeometry.tee(700.0, 250.0, 350.0, 400.0)
    private val ell = ColumnSectionGeometry.ell(400.0, 600.0, 300.0)

    /** A 700 x 250 flange over a 350 x 400 web: 700 x 650 overall, area 315000 mm2, centroid 380.5556 from the bottom. */
    @Test
    fun `the compression zone is the section cut by the stress block, not a rectangle stand-in`() {
        // At a = 312 mm from the top the block reaches down to y = 650 - 312 = 338: the web contributes 350 x 62 = 21700
        // mm2 (centroid y = 369) and the flange 700 x 250 = 175000 mm2 (centroid y = 525).
        // Area = 196700. Centroid = (21700 x 369 + 175000 x 525) / 196700 = 99882300 / 196700 = 507.7900.
        val zone = ColumnSectionPm.compressionZone(tee, 312.0, true)
        assertEquals("zone area at a = 312 mm", 196_700.0, zone.areaMm2, 1e-6)
        assertEquals("zone centroid at a = 312 mm", 507.7900, zone.centroidYMm, 1e-3)

        // The whole section is the zone at a = depth, which is the check that the clipper has not lost a piece of a
        // section with a re-entrant corner: 315000 mm2 and the T's own centroid.
        val full = ColumnSectionPm.compressionZone(tee, 650.0, true)
        assertEquals("full section area", 315_000.0, full.areaMm2, 1e-6)
        assertEquals("full section centroid", 380.5556, full.centroidYMm, 1e-3)
    }

    /** The closed forms: fc = 0.67 x 30 / 1.5 = 13.4 N/mm2, steel 12 x pi x 25^2 / 4 = 5890.49 mm2 at 420 / 1.15. */
    @Test
    fun `the ends of the diagram are the two closed forms`() {
        val curve = ColumnSectionPm.ecp(tee, cover, tie, bar, 12, 30.0, 420.0)
        assertTrue("a diagram was formed", curve.points.isNotEmpty())
        // Pure compression: 13.4 x 315000 = 4221000 N of concrete, plus 5890.49 x (365.2174 - 13.4) = 2072431 N of
        // steel, the block's stress deducted from the bars it covers. 6293431 N = 6293.43 kN.
        assertEquals("P0", 6293.43, curve.points.maxOf { it.axialKn }, 0.5)
        // Pure tension: -5890.49 x 365.2174 / 1000 = -2151.31 kN, no concrete at all.
        assertEquals("pure tension", -2151.31, curve.points.minOf { it.axialKn }, 0.5)
        // The T's plastic centroid is below its geometric one, so the top of the curve carries a moment. It is the
        // offset times P0 and it is reported rather than absorbed: -1.486 x 6293.43 / 1000 = -9.35 kN.m.
        assertEquals("plastic centroid offset", -1.486, curve.plasticCentroidOffsetMm, 0.01)
        assertEquals("moment at pure compression", -9.35, curve.points.maxBy { it.axialKn }.momentKnM, 0.02)
        assertTrue("the basis states the offset", curve.basis.contains("plastic centroid"))
    }

    /**
     * The finding this file exists for: a T's diagram is two curves, not one. Collapsing them into a single list sorted
     * by axial load interpolates across the join and answers a number the section does not have - on the first version
     * of this engine it answered 0.0 kN.m sagging at P = 2000 kN.
     */
    @Test
    fun `sagging and hogging are different capacities at the same axial load`() {
        val curve = ColumnSectionPm.ecp(tee, cover, tie, bar, 12, 30.0, 420.0)
        val saggingAt2000 = ColumnSectionPm.momentCapacityAt(curve, 2000.0, positiveMoment = true)
        val hoggingAt2000 = ColumnSectionPm.momentCapacityAt(curve, 2000.0, positiveMoment = false)
        assertTrue("sagging capacity at 2000 kN", saggingAt2000 > 0.0)
        assertTrue("hogging capacity at 2000 kN", hoggingAt2000 > 0.0)
        assertTrue("the two branches differ at 2000 kN", abs(saggingAt2000 - hoggingAt2000) > 1.0)
        // Flange in compression (sagging) carries more than the web in compression at this load.
        assertTrue("flange in compression governs at 2000 kN", saggingAt2000 > hoggingAt2000)

        // The second load, because one load cannot tell a two-curve diagram from a one-curve one that happens to cross
        // here: at 1000 kN the order reverses, and the same assertion has to hold the other way round.
        val saggingAt1000 = ColumnSectionPm.momentCapacityAt(curve, 1000.0, positiveMoment = true)
        val hoggingAt1000 = ColumnSectionPm.momentCapacityAt(curve, 1000.0, positiveMoment = false)
        assertTrue("the two branches differ at 1000 kN", abs(saggingAt1000 - hoggingAt1000) > 1.0)
        assertTrue("the web in compression governs at 1000 kN", hoggingAt1000 > saggingAt1000)
    }

    /** The same engine on the L, whose single re-entrant corner the clipper and the bar placement both have to survive. */
    @Test
    fun `the L section forms a diagram too`() {
        val curve = ColumnSectionPm.ecp(ell, cover, tie, bar, 8, 30.0, 420.0)
        assertTrue("a diagram was formed for the L", curve.points.isNotEmpty())
        // L 400 x 600 with a 300 mm thickness: area 400 x 300 + 300 x 300 = 210000 mm2, centroid 278.5714 from the
        // bottom. 13.4 x 210000 = 2814000 N of concrete, plus 8 x 490.874 = 3926.99 mm2 of steel at
        // (365.2174 - 13.4) = 351.8174 = 1381583 N net of the block it displaces, = 4195583 N = 4195.58 kN.
        assertEquals("L P0", 4195.58, curve.points.maxOf { it.axialKn }, 0.5)
        val zone = ColumnSectionPm.compressionZone(ell, 600.0, true)
        assertEquals("L full zone area", 210_000.0, zone.areaMm2, 1e-6)
    }
}
