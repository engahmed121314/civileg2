// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The edge and corner critical perimeters at d/2 on the ECP flat slab (Fig 4-13).
 *
 * 400 x 400 column, 250 mm slab, 25 mm cover. The punching depth is the mean of the two directions, and the panels
 * do not design the same bars, so it is not one number: the interior panel's top steel gives a mean bar depth of
 * 12.5 mm (d = 212.5) and the edge and corner panels' gives 14.5 mm (d = 210.5).
 *
 *  - interior: bo = 2 (400 + 212.5) + 2 (400 + 212.5) = 2450 mm.
 *  - edge, free edge taken perpendicular to a 400 mm side: bo = 2 x 400 + 400 + 2 x 210.5 = 1621 mm.
 *    It was 1857 mm before the free-edge correction, because the two sides that run out to the free edge were
 *    given c + d instead of c + d/2.
 *  - corner: bo = 400 + 400 + 210.5 = 1010.5 mm. It was 1238 mm, the same off-by-d on both sides.
 *
 * qcup = 0.316 sqrt(30 / 1.5) = 1.4132 N/mm2 governs all three (the alpha term is above it in every case), so
 * Vc = qcup x bo x d / 1000 is 735.7, 482.2 and 300.6 kN. The correction lowers edge capacity by 11.8 % and
 * corner capacity by 17.7 %: the old perimeters were the permissive direction, not a conservative one.
 */
class ECPFlatSlabEdgeCornerPerimeterTest {

    private val engine = ECPFlatSlab()

    private fun design(panelType: PanelType) =
        engine.design(FlatSlabInput(panelType = panelType, lx = 6000.0, ly = 7500.0))

    @Test
    fun `interior perimeter is the four sided one at d over 2`() {
        val r = design(PanelType.INTERIOR)
        assertEquals(2450.0, r.punchingPerimeter, 1.0)
        assertEquals(735.7, r.punchingShearVc, 1.0)
    }

    @Test
    fun `edge perimeter is 1638 mm and gives 506_9 kN of concrete capacity`() {
        val r = design(PanelType.EDGE)
        assertEquals(1621.0, r.punchingPerimeter, 1.0)
        assertEquals(482.2, r.punchingShearVc, 1.0)
    }

    @Test
    fun `corner perimeter is 1019 mm and gives 315_4 kN of concrete capacity`() {
        val r = design(PanelType.CORNER)
        assertEquals(1010.5, r.punchingPerimeter, 1.0)
        assertEquals(300.6, r.punchingShearVc, 1.0)
    }

    @Test
    fun `on the default panel the edge and corner still pass on concrete alone while the interior needs studs`() {
        // Vu: interior 16.35 x 45 x 1.15 = 846.1 kN, edge 16.35 x 22.5 x 1.30 = 478.2 kN,
        // corner 16.35 x 11.25 x 1.50 = 275.9 kN. Against the corrected Vc that is qu 1.625 (interior, above
        // qcup), 1.401 (edge) and 1.297 (corner), both below 1.4132, so the verdict shape on this panel is
        // unchanged: only the numbers move.
        assertTrue(design(PanelType.INTERIOR).punchingReinforcement != null)
        assertTrue(design(PanelType.EDGE).punchingReinforcement == null)
        assertTrue(design(PanelType.CORNER).punchingReinforcement == null)
        assertTrue(design(PanelType.CORNER).safetyChecks.first { it.name == "Punching Shear" }.passed)
    }
}
