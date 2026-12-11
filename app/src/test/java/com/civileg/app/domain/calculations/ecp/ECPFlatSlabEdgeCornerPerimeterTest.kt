package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The edge and corner critical perimeters at d/2 on the ECP flat slab (Fig 4-13).
 *
 * 400 x 400 column, 250 mm slab, 25 mm cover. The depth is the mean of the two directions from the two column-strip
 * top bars the design chose, so it is not one number for all three panel positions: the interior panel designs phi12
 * in X and phi14 in Y and gets d = 250 - 25 - (12 + 14)/2 = 212 mm, while the edge and corner panels design phi14 in X
 * and phi16 in Y and get d = 250 - 25 - (14 + 16)/2 = 210 mm.
 *
 *  - interior: bo = 2 (400 + 212) + 2 (400 + 212) = 2448 mm.
 *  - edge, free edge taken perpendicular to a 400 mm side: bo = 2 x 400 + 400 + 2 x 210 = 1620 mm.
 *    It was 1857 mm when the two sides that run out to the free edge were given c + d instead of c + d/2.
 *  - corner: bo = 400 + 400 + 210 = 1010 mm. It was 1238 mm, the same off-by-d on both sides.
 *
 * qcup = 0.316 sqrt(30 / 1.5) = 1.4132 N/mm2 governs all three (the alpha term is above it in every case), so
 * Vc = qcup x bo x d / 1000 is 733.4, 480.8 and 299.7 kN.
 */
class ECPFlatSlabEdgeCornerPerimeterTest {

    private val engine = ECPFlatSlab()

    private fun design(panelType: PanelType) =
        engine.design(FlatSlabInput(panelType = panelType, lx = 6000.0, ly = 7500.0))

    @Test
    fun `interior perimeter is the four sided one at d over 2`() {
        val r = design(PanelType.INTERIOR)
        assertEquals(2448.0, r.punchingPerimeter, 1.0)
        assertEquals(733.4, r.punchingShearVc, 1.0)
    }

    @Test
    fun `edge perimeter is 1620 mm and gives 480_8 kN of concrete capacity`() {
        val r = design(PanelType.EDGE)
        assertEquals(1620.0, r.punchingPerimeter, 1.0)
        assertEquals(480.8, r.punchingShearVc, 1.0)
    }

    @Test
    fun `corner perimeter is 1010 mm and gives 299_7 kN of concrete capacity`() {
        val r = design(PanelType.CORNER)
        assertEquals(1010.0, r.punchingPerimeter, 1.0)
        assertEquals(299.7, r.punchingShearVc, 1.0)
    }

    @Test
    fun `on the default panel the edge and corner still pass on concrete alone while the interior needs studs`() {
        // Vu: interior 16.35 x 45 x 1.15 = 846.1 kN, edge 16.35 x 22.5 x 1.30 = 478.2 kN,
        // corner 16.35 x 11.25 x 1.50 = 275.9 kN. Against Vc that is qu 1.630 (interior, above qcup 1.4132),
        // 1.406 (edge) and 1.302 (corner), both below qcup, so the verdict shape on this panel is unchanged:
        // only the numbers move.
        assertTrue(design(PanelType.INTERIOR).punchingReinforcement != null)
        assertTrue(design(PanelType.EDGE).punchingReinforcement == null)
        assertTrue(design(PanelType.CORNER).punchingReinforcement == null)
        assertTrue(design(PanelType.CORNER).safetyChecks.first { it.name == "Punching Shear" }.passed)
    }
}
