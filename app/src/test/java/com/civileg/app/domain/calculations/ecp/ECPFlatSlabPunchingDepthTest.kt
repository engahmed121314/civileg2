package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The punching section is measured to the top bar the design chose, not to a bar nobody designed.
 *
 * The engine used to take the punching depth as h - cover - phi12/2 whatever the flexure design above had picked,
 * so a panel whose column-strip top steel came out at phi16 or phi20 was checked at a depth 2 to 4 mm deeper than
 * the section has. Eq 4-44 puts that depth into the perimeter bo, and Eq 4-46 into the capacity vc, so the error
 * was in the unsafe direction on both.
 */
class ECPFlatSlabPunchingDepthTest {
    private val engine = ECPFlatSlab()

    @Test
    fun punchingCheck_takesItsDepthFromTheBarItIsGiven() {
        // 200 slab, 20 cover: phi12 puts the centroid 6 mm below the cover datum, phi16 8 mm, and the depth Eq 4-44
        // divides by follows.
        val assumed = engine.punchingCheck(
            vu = 300.0, fcu = 30.0, fy = 400.0,
            slabThickness = 200.0, dropThickness = 0.0,
            columnWidth = 400.0, columnDepth = 400.0,
            cover = 20.0, panelType = PanelType.INTERIOR, edgeOffsetMm = null
        )
        assertEquals(200.0 - 20.0 - 6.0, assumed.d, 1e-9)

        val chosen = engine.punchingCheck(
            vu = 300.0, fcu = 30.0, fy = 400.0,
            slabThickness = 200.0, dropThickness = 0.0,
            columnWidth = 400.0, columnDepth = 400.0,
            cover = 20.0, panelType = PanelType.INTERIOR, edgeOffsetMm = null,
            topBarDepthMm = 8.0
        )
        assertEquals(200.0 - 20.0 - 8.0, chosen.d, 1e-9)
        // A smaller d makes both the perimeter and the capacity smaller on the same demand: the check cannot come
        // out more favourable for being measured to a deeper bar.
        assertTrue(chosen.bo < assumed.bo)
        assertTrue(chosen.vc < assumed.vc)
    }

    @Test
    fun design_measuresThePunchingSectionToTheTopBarItDesigned() {
        // A panel heavy enough that the column-strip top steel is not phi12: 7 x 7 m, 200 mm, 500 mm column,
        // fcu 30, fy 400, live load 5 kN/m2.
        val input = FlatSlabInput(
            lx = 7000.0, ly = 7000.0, slabThickness = 200.0,
            columnWidth = 500.0, columnDepth = 500.0,
            fcu = 30.0, fy = 400.0, liveLoad = 5.0, floorFinish = 2.0, clearCover = 25.0
        )
        val r = engine.design(input)
        // Interior column, equal sides: bo = 4 (c + d), so the d the engine used is bo/4 - c. The section carries one d
        // for both directions, which is the outer layer's, so the bar that sets it is the X-direction top bar. The layer
        // offset between the two directions is not modelled by this engine and this pin does not pretend that it is.
        val dUsed = r.punchingPerimeter / 4.0 - 500.0
        val diaX = r.columnStripTopRebar.diameter.toDouble()
        val expected = 200.0 - 25.0 - diaX / 2.0
        assertEquals(expected, dUsed, 1e-6)
    }
}
