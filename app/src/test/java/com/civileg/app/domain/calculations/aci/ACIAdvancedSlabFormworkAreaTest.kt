package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.PrestressType
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Formwork area on the ACI advanced slab path is an absolute area in m2.
 *
 * The slab spans this engine receives are metres (the form defaults to "5.0", and the SBC engines
 * multiply the same fields straight into m2 - SBCSolidSlabKind.kt:103, SBCTwoWaySlab.kt:156, asserted
 * at 25.0 m2 in SBCSolidSlabKindTest). The path divided by 1e6 as if the spans were millimetres, so a
 * 5.0 x 6.0 m panel returned 0.00003 m2 and the surface printed "Formwork 0.0 m2". Formwork feeds the
 * priced estimate, so every number below fails on the parent for the right reason: the value, not a
 * crash.
 */
class ACIAdvancedSlabFormworkAreaTest {

    private val engine = ACIAdvancedSlab()
    private val simple = SlabSupportConditions(
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
    )

    private fun formwork(slab: SlabType): Double = engine.designSlab(
        slabType = slab,
        fcu = 30.0,
        fy = 420.0,
        deadLoad = 2.0,
        liveLoad = 3.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    ).formworkArea

    @Test
    fun `solid 5 by 6 m panel reports 30 m2`() {
        val area = formwork(SlabType.Solid(thickness = 200.0, shortSpan = 5.0, longSpan = 6.0, supportConditions = simple))
        assertEquals("5.0 x 6.0 m soffit is 30.0 m2", 30.0, area, 1e-6)
    }

    @Test
    fun `two-way 5 by 6 m panel reports 30 m2`() {
        val area = formwork(SlabType.TwoWay(thickness = 200.0, shortSpan = 5.0, longSpan = 6.0, supportConditions = simple))
        assertEquals(30.0, area, 1e-6)
    }

    @Test
    fun `one-way 5 m span by 4 m width reports 20 m2`() {
        val area = formwork(SlabType.OneWay(thickness = 200.0, span = 5.0, width = 4.0, endCondition = EdgeCondition.SIMPLY_SUPPORTED))
        assertEquals(20.0, area, 1e-6)
    }

    @Test
    fun `flat plate 6 by 7 m panel reports 42 m2`() {
        val area = formwork(SlabType.FlatPlate(thickness = 200.0, panelLength = 6.0, panelWidth = 7.0, columnSize = 400.0))
        assertEquals(42.0, area, 1e-6)
    }

    @Test
    fun `flat slab 6 by 7 m panel reports 42 m2`() {
        val area = formwork(
            SlabType.FlatSlab(
                thickness = 200.0, dropPanelThickness = 250.0, dropPanelSize = 1.5,
                panelLength = 6.0, panelWidth = 7.0, columnSize = 400.0
            )
        )
        assertEquals(42.0, area, 1e-6)
    }

    @Test
    fun `precast 6 m by 1_2 m unit reports 7_2 m2`() {
        val area = formwork(
            SlabType.Precast(
                thickness = 200.0, width = 1.2, length = 6.0, toppingThickness = 50.0,
                prestressType = PrestressType.PRETENSIONED
            )
        )
        assertEquals(7.2, area, 1e-6)
    }

    @Test
    fun `waffle formwork is soffit plus rib sides from the rib geometry`() {
        // 5.0 x 6.0 m = 30.0 m2 of soffit, plus both faces of ribs 300 mm deep at 600 mm centres in both
        // directions: 4 x 0.300 / 0.600 = 2.0 m2 of rib side per m2 of plan, so 30.0 x 3.0 = 90.0 m2.
        val area = formwork(
            SlabType.Waffle(
                totalThickness = 350.0, ribWidth = 120.0, ribDepth = 300.0, ribSpacing = 600.0,
                shortSpan = 5.0, longSpan = 6.0, supportConditions = simple
            )
        )
        assertEquals(90.0, area, 1e-6)
    }

    @Test
    fun `a hordi slab reports no formwork area rather than an invented one`() {
        // The app carries no width for a hordi slab, so there is no plan area to claim. Zero makes the
        // surface refuse instead of printing a number built from a width nobody entered.
        val area = formwork(
            SlabType.Hordi(
                totalThickness = 300.0, ribWidth = 120.0, ribSpacing = 500.0,
                blockWidth = 380.0, blockHeight = 200.0, span = 5.0, supportConditions = simple
            )
        )
        assertEquals(0.0, area, 1e-9)
    }
}
