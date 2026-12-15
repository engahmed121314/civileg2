package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.column.ColumnBarDistribution
import com.civileg.app.domain.calculations.ecp.ECPColumn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The biaxial check of ECP 203-2025 Eq 6-47 with Table 6-12-ج, on the steel that actually sits in each
 * axis's extreme layers.
 *
 * The numbers below are hand-computed from the page and from the section, not read back from the code:
 *  - a 300 x 600 section with 8 bars of 16 mm has 1608.5 mm2 in total; the perimeter rule puts the two extra pairs on the
 *    vertical faces, so the layers about x (top and bottom faces) carry 2 bars each and the layers about y (the two side
 *    faces) carry 4 bars each;
 *  - about x that is 2 x 2 bars = 804.2 mm2, about y 2 x 4 bars = 1608.5 mm2;
 *  - d' is the engine's own centroid inset, cover 40 + tie 10 + half of D16 = 58 mm, because the cover this engine
 *    carries is its 40 mm minimum. The numbers below were recomputed at that d' when the diagram stopped using the
 *    literal 50, by the same hand walk the commit that changed it used: a bracket of two neutral-axis depths around
 *    Pu = 1000 kN, each point from Cc = 0.67 x 30 / 1.5 x b x a, the two steel forces at 365.217 MPa (fy / 1.15), and
 *    a straight interpolation between them.
 */
class FrameColumnBiaxialTest {

    private val fcu = 30.0
    private val fy = 420.0

    @Test
    fun `each axis gets the steel that sits in its own extreme layers`() {
        val split = ColumnBarDistribution.of(300.0, 600.0, 50.0, 10.0, 16.0, 8)
        assertTrue(split.placed)
        // 8 x 201.06 = 1608.5 mm2 in the section, and the two axes do not each get all of it.
        assertEquals(1608.5, split.totalAreaMm2, 0.2)
        assertEquals(804.2, split.aboutX!!.twoLayerTotalMm2, 0.2)
        assertEquals(1608.5, split.aboutY!!.twoLayerTotalMm2, 0.2)
        assertEquals(2, split.aboutX!!.layerABars)
        assertEquals(4, split.aboutY!!.layerABars)
    }

    @Test
    fun `the capacity the symmetric assumption would have used is higher than the axis can carry`() {
        // The old route handed the whole area to each axis with b and h swapped. For this layout that gives 315.4 kN.m
        // about x where the steel actually in those layers gives 245.3 kN.m: a 28.6 per cent overstatement on the axis
        // whose layers are the thin ones. The overstatement is not confined to the weak axis, which is why the join uses
        // the distribution for both.
        val split = ColumnBarDistribution.of(300.0, 600.0, 50.0, 10.0, 16.0, 8)
        val engine = ECPColumn()
        val symmetricX = engine.uniaxialMomentCapacity(fcu, fy, 300.0, 600.0, split.symmetricTotalMm2, 1000.0, 16.0)
        val check = FrameColumnBiaxial.check(fcu, fy, 300.0, 600.0, 50.0, 10.0, 16.0, 8, 1000.0, 50.0, 30.0, 2500.0)
        assertEquals(315.386, symmetricX, 0.01)
        assertEquals(245.311, check.capacityXKnM, 0.01)
        assertTrue("the split route must not exceed the symmetric one", check.capacityXKnM < symmetricX)
    }

    @Test
    fun `the factor is Eq 6-47 with the alpha of the tabulated row at or below the ratio`() {
        // Pu(applied)/Pu = 1000 / 2500 = 0.40, which is the table's own 1.20 point: alpha = 1.20, not interpolated.
        // factor = (50 / 245.311)^1.20 + (30 / 137.415)^1.20 = 0.148287 + 0.161029 = 0.30932, so the section passes.
        val r = FrameColumnBiaxial.check(fcu, fy, 300.0, 600.0, 50.0, 10.0, 16.0, 8, 1000.0, 50.0, 30.0, 2500.0)
        assertTrue(r.assessed)
        assertEquals(0.40, r.axialRatio, 1e-9)
        assertEquals(1.20, r.alphaC, 1e-9)
        assertEquals(245.311, r.capacityXKnM, 0.01)
        assertEquals(137.415, r.capacityYKnM, 0.01)
        assertEquals(0.20382, r.utilizationX, 1e-4)
        assertEquals(0.21832, r.utilizationY, 1e-4)
        assertEquals(0.30932, r.factor, 1e-4)
        assertTrue(r.passes)
        // The two terms are (0.20382)^1.2 = 0.148287 and (0.21832)^1.2 = 0.161029, so y carries the larger share and is
        // the governing axis: 0.148287 + 0.161029 = 0.30932.
        assertEquals("y", r.governingAxis)
    }

    @Test
    fun `a ratio between the table's points takes the lower row and does not interpolate`() {
        // 1250 / 2500 = 0.50 falls between the 1.20 point at 0.40 and the 1.25 point at 0.6. The app takes 1.20, the
        // conservative side, and the ratio is reported so a reviewer can see which row was taken.
        val r = FrameColumnBiaxial.check(fcu, fy, 300.0, 600.0, 50.0, 10.0, 16.0, 8, 1250.0, 50.0, 30.0, 2500.0)
        assertEquals(0.50, r.axialRatio, 1e-9)
        assertEquals(1.20, r.alphaC, 1e-9)
    }

    @Test
    fun `a section whose bars cannot be placed is refused rather than given a capacity`() {
        val r = FrameColumnBiaxial.check(fcu, fy, 300.0, 600.0, 50.0, 10.0, 16.0, 3, 1000.0, 50.0, 30.0, 2500.0)
        assertFalse(r.assessed)
        assertTrue("the reason names the layout rule: '${r.reason}'", r.reason.contains("four corner bars"))
        assertFalse(r.passes)
    }

    @Test
    fun `a ratio that cannot be formed refuses the check instead of taking the most favourable alpha`() {
        // No Eq 4-12-a capacity means no first column of Table 6-12-ج. Falling back to a ratio of 1.0 would hand out the
        // largest alpha, which is the least favourable to the code and the most favourable to the member.
        val r = FrameColumnBiaxial.check(fcu, fy, 300.0, 600.0, 50.0, 10.0, 16.0, 8, 1000.0, 50.0, 30.0, 0.0)
        assertFalse(r.assessed)
        assertTrue(r.reason.contains("Table 6-12-c"))
        assertFalse(r.passes)
    }
}
