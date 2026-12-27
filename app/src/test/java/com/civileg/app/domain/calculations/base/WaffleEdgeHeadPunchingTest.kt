package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The edge head check, ECP 203-2025 6-2-5-7-1 with the truncated perimeter of 4-2-2-4.
 *
 * The vertical-load stress uses the perimeter cut by the free-edge distance, and the capacity of Eq 4-46-a takes the
 * position's alpha (3 for an edge), so an edge head is not an interior head with a different moment. The transferred
 * stress comes from the edge transfer geometry: C_AB as the arm, J_cy of Eq 6-24a.
 */
class WaffleEdgeHeadPunchingTest {

    private val edge = ColumnPlacement(ColumnPosition.EDGE, edgeOffsetMm = 100.0)

    private fun hp(placement: ColumnPlacement) = WaffleHeadCalc.punchingEdgeWithTransfer(
        fcu = 30.0, headSizeMm = 1000.0, columnMm = 400.0, ribSpacingMm = 600.0,
        totalDepthMm = 300.0, ruKn = 400.0, wuKnM2 = 10.0, momentKnM = 50.0, l2Mm = 6000.0, placement = placement
    )

    @Test
    fun `the vertical stress uses the truncated perimeter and the edge transfer`() {
        val r = hp(edge)
        val d = WaffleHeadCalc.effectiveDepth(300.0)
        // truncated: 2a + b + 2d + 2e with a = b = 400 and e = 100
        val bo = 2.0 * 400.0 + 400.0 + 2.0 * d + 2.0 * 100.0
        val qup = 400.0 - 10.0 * (400.0 + d) * (400.0 + d) / 1e6
        assertEquals(qup * 1000.0 / (bo * d), r.verticalStressMpa, 1e-9)
        assertTrue("a positive moment has to add a positive stress: ${r.transferredStressMpa}", r.transferredStressMpa > 0.0)
        assertEquals(r.verticalStressMpa + r.transferredStressMpa, r.totalStressMpa, 1e-12)
        // The arm is C_AB for this head's own effective depth (d = 300 - 25 - 1.5 x 16 = 251), not the 156.25 that
        // belongs to d = 200: leg = 400 + d/2, perimeter = (c + d) + 2 leg, C_AB = leg^2 / perimeter.
        val leg = 400.0 + 0.5 * d
        assertEquals(leg * leg / ((400.0 + d) + 2.0 * leg), r.transfer.armMm, 1e-9)
    }

    @Test
    fun `an edge head with no free-edge distance is not assessed rather than assumed`() {
        val r = hp(ColumnPlacement(ColumnPosition.EDGE))
        assertTrue("no distance, no stress: ${r.totalStressMpa}", r.totalStressMpa.isNaN())
        assertFalse("and the ratio is a marker, not a number", r.utilizationRatio.isFinite())
    }
}
