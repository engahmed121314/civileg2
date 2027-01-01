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
 *  - about x that is 2 x 2 bars = 804.2 mm2, about y 2 x 4 bars = 1608.5 mm2.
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
        // The old route handed the whole area to each axis with b and h swapped. On ONE section - this member's cover 50
        // for both routes, which is what makes the comparison a comparison - that gives 308.47 kN.m about x where the
        // steel actually in those layers gives 241.85 kN.m: a 27.5 per cent overstatement on the axis whose layers are
        // the thin ones. The overstatement is not confined to the weak axis, which is why the join uses the distribution
        // for both. The cover-40 value is kept beside it: 314.23 kN.m, the same symmetric route on the section the
        // biaxial check used to be formed on, so the old path is still measured and the move is the cover's.
        val split = ColumnBarDistribution.of(300.0, 600.0, 50.0, 10.0, 16.0, 8)
        val symmetricX = ECPColumn(50.0).uniaxialMomentCapacity(fcu, fy, 300.0, 600.0, split.symmetricTotalMm2, 1000.0)
        val symmetricXAtTheOldCover = ECPColumn(40.0).uniaxialMomentCapacity(fcu, fy, 300.0, 600.0, split.symmetricTotalMm2, 1000.0)
        val check = FrameColumnBiaxial.check(fcu, fy, 300.0, 600.0, 50.0, 10.0, 16.0, 8, 1000.0, 50.0, 30.0, 2500.0)
        assertEquals(308.47, symmetricX, 0.5)
        assertEquals(314.23, symmetricXAtTheOldCover, 0.5)
        assertEquals(241.85, check.capacityXKnM, 0.5)
        assertTrue("the split route must not exceed the symmetric one", check.capacityXKnM < symmetricX)
    }

    @Test
    fun `the factor is Eq 6-47 with the alpha of the tabulated row at or below the ratio`() {
        // Pu(applied)/Pu = 1000 / 2500 = 0.40, which is the table's own 1.20 point: alpha = 1.20, not interpolated.
        // The capacities are the member's cover now, 50 mm, not the 40 the check used to be formed at: d' goes from
        // 40 + 10 + 8 = 58 to 68 mm, which on this 300 x 600 section takes the x lever arm from 542 to 532 mm and the y
        // lever from 242 to 232. The x capacity falls 244.7348 -> 241.8515 and the y 135.7531 -> 126.7512; y falls by
        // more than its lever because at Pu = 1000 kN it sits nearer the compression-controlled part of the diagram,
        // where the same 10 mm of steel depth costs more moment.
        // factor = (50 / 241.8515)^1.20 + (30 / 126.7512)^1.20 = 0.20674^1.20 + 0.23668^1.20 = 0.15091 + 0.17737
        //        = 0.32828, so the section passes.
        val r = FrameColumnBiaxial.check(fcu, fy, 300.0, 600.0, 50.0, 10.0, 16.0, 8, 1000.0, 50.0, 30.0, 2500.0)
        assertTrue(r.assessed)
        assertEquals(0.40, r.axialRatio, 1e-9)
        assertEquals(1.20, r.alphaC, 1e-9)
        assertEquals(241.852, r.capacityXKnM, 0.01)
        assertEquals(126.751, r.capacityYKnM, 0.01)
        assertEquals(0.20674, r.utilizationX, 1e-4)
        assertEquals(0.23668, r.utilizationY, 1e-4)
        assertEquals(0.32826, r.factor, 1e-4)
        assertTrue(r.passes)
        // The two terms are (0.20674)^1.2 = 0.15091 and (0.23668)^1.2 = 0.17737, so y carries the larger share and is
        // the governing axis: (50/241.8515)^1.20 = 0.15091 and (30/126.7512)^1.20 = 0.17737, sum 0.32828.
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
