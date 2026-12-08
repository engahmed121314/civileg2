package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP punching depth belongs to the bar the design chose, not to a fixed 12 mm literal.
 *
 * The engine's convention is the depth to the outer layer's centroid, h - cover - dbX/2. Hand, on a 250 mm
 * slab with 25 mm cover: a phi 12 X bar gives 250 - 25 - 6 = 219 mm, a phi 16 gives 250 - 25 - 8 = 217 mm.
 * The literal gave 219 for both.
 */
class ECPFlatSlabPunchingBarTest {

    private fun punch(barX: Double) = ECPFlatSlab().punchingCheck(
        vu = 300.0, fcu = 30.0, fy = 420.0,
        slabThickness = 250.0, dropThickness = 0.0,
        columnWidth = 400.0, columnDepth = 400.0,
        cover = 25.0, panelType = PanelType.INTERIOR, edgeOffsetMm = null,
        barDiameterX = barX
    )

    @Test
    fun theDepthFollowsTheChosenBar() {
        assertEquals(219.0, punch(12.0).d, 1e-9)
        assertEquals(217.0, punch(16.0).d, 1e-9)
        assertEquals(220.0, punch(10.0).d, 1e-9)
    }

    @Test
    fun aDeeperBarRaisesTheDemandAtTheSameLoad() {
        val small = punch(12.0)
        val large = punch(16.0)
        assertEquals(300.0, small.vu, 1e-9)
        assertEquals(300.0, large.vu, 1e-9)
        assertTrue("the critical perimeter shrinks with d", large.bo < small.bo)
        assertTrue("and so does the capacity", large.vc < small.vc)
    }
}
