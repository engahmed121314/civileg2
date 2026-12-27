// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.ColumnPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The outer critical section d/2 beyond the stud zone (ECP 203-2025 4-2-2-3 item 3-b, Fig 4-14) for edge and
 * corner columns.
 *
 * Section: 400 x 400 column, d = 219 mm, s = floor(219/2/5) x 5 = 105 mm, lambdaS = 1, rootF = sqrt(30/1.5) =
 * 4.4721. qcup at the outer section is the 0.316 rootF term, 1.4132 N/mm2, for every outline here, so a row count
 * is decided by Vu/(bo_out d) against that one number.
 *
 * Edge column, free edge on the column face (e = 0), Vu = 1500 kN. The outline is the Fig 4-14 diamond cut by the
 * free edge: Vs = Vl = 200 + La + 109.5, near vertex at 200, so bo = 2 sqrt2 Vs + 2 sqrt(200^2 + Vs^2), and the
 * governing qcup moves with bo because the alpha term is 0.8 (4d/bo + 0.2) rootF:
 *   n = 7: La = 735, Vs = 1044.5, bo = 2954.3 + 2127.0 = 5081.3, qa = 1.332, qu = 1.348 (fails)
 *   n = 8: La = 840, Vs = 1149.5, bo = 3251.2 + 2333.6 = 5584.8, qa = 1.277, qu = 1.226 (passes)
 * The interior column on the same demand needs 6 rows (5314 mm at n = 6), so the free edge costs two rows here.
 */
class ECPFlatSlabOuterSectionTest {

    private val engine = ECPFlatSlab()
    private val rootF = Math.sqrt(20.0)

    private fun rows(vu: Double, position: ColumnPosition, edge: Double?) =
        engine.outerSectionRows(vu, 219.0, 105.0, 400.0, 400.0, 1.0, rootF, 400.0, 400.0, position, edge).rows

    /**
     * Item 6 of 4-2-2-3 puts the stud zone's extension on the column axes: at least one-sixth of
     * the larger bay, at most one-quarter of the smaller. On the DXF panel (6000 x 7500, 400 column, s = 105) the
     * floor is 7500/6 = 1250 mm from the axis, which is 200 + 10 x 105, so ten rows, and the ceiling of 6000/4 =
     * 1500 is not binding. The floor is a step, not a fit, so it is pinned either side: at 7400 the floor is 1233 and
     * ten rows still clear it, at 7600 it is 1267 and the count goes to eleven.
     */
    @Test
    fun `item 6 sets the stud zone on the larger bay and the count steps with the bay length`() {
        val at7500 = engine.outerSectionRows(
            846.1, 219.0, 105.0, 400.0, 400.0, 1.0, rootF, 400.0, 400.0, ColumnPosition.INTERIOR, null, 7500.0, 6000.0
        )
        assertEquals("ten rows reach the sixth of the larger bay", 10, at7500.rows)
        assertEquals(200.0 + 10 * 105.0, at7500.reachMm, 1e-9)
        assertEquals(7500.0 / 6.0, at7500.minReachMm!!, 1e-9)
        assertEquals(6000.0 / 4.0, at7500.maxReachMm!!, 1e-9)

        val below = engine.outerSectionRows(
            846.1, 219.0, 105.0, 400.0, 400.0, 1.0, rootF, 400.0, 400.0, ColumnPosition.INTERIOR, null, 7400.0, 6000.0
        )
        assertEquals("at 7400 the floor is 1233 and ten rows still clear it", 10, below.rows)

        val above = engine.outerSectionRows(
            846.1, 219.0, 105.0, 400.0, 400.0, 1.0, rootF, 400.0, 400.0, ColumnPosition.INTERIOR, null, 7600.0, 6000.0
        )
        assertEquals("at 7600 the floor is 1267 and the count steps to eleven", 11, above.rows)
    }

    @Test
    fun `interior outline on the same demand needs six rows`() {
        assertEquals(6, engine.outerSectionLines(1500.0, 219.0, 105.0, 400.0, 400.0, 1.0, rootF, 400.0, 400.0))
    }

    @Test
    fun `edge column at the free edge needs eight rows for the same 1500 kN`() {
        assertEquals(8, rows(1500.0, ColumnPosition.EDGE, 0.0))
    }

    @Test
    fun `an edge whose free edge stands beyond the outermost vertex changes nothing`() {
        // e = 5000 mm: no vertex reaches it, so the outline is the full diamond and the row count is the interior one.
        assertEquals(6, rows(1500.0, ColumnPosition.EDGE, 5000.0))
        assertEquals(6, rows(1500.0, ColumnPosition.CORNER, 5000.0))
    }

    @Test
    fun `a corner column needs more rows than an edge on the same demand`() {
        val edge = rows(1500.0, ColumnPosition.EDGE, 0.0)
        val corner = rows(1500.0, ColumnPosition.CORNER, 0.0)
        assertTrue("corner $corner must exceed edge $edge", corner > edge)
    }

    @Test
    fun `the nearer the free edge the more rows`() {
        val near = rows(1500.0, ColumnPosition.EDGE, 0.0)
        val mid = rows(1500.0, ColumnPosition.EDGE, 300.0)
        val far = rows(1500.0, ColumnPosition.EDGE, 5000.0)
        assertTrue("near $near, mid $mid, far $far", near >= mid && mid >= far)
    }

    @Test
    fun `the item 6 minimum raises the count above what the concrete needs`() {
        // 8000 x 8000 bays, 400 x 400 column, s = 105: the minimum is 8000/6 = 1333.3 mm from the column axis, and
        // the reinforcement reaches 200 + n 105 from it, so n = 11 (1355 mm). The concrete alone is satisfied at 6.
        val withoutSpans = engine.outerSectionRows(
            1500.0, 219.0, 105.0, 400.0, 400.0, 1.0, rootF, 400.0, 400.0, ColumnPosition.INTERIOR, null
        )
        val withSpans = engine.outerSectionRows(
            1500.0, 219.0, 105.0, 400.0, 400.0, 1.0, rootF, 400.0, 400.0, ColumnPosition.INTERIOR, null, 8000.0, 8000.0
        )
        assertEquals(6, withoutSpans.rows)
        assertEquals(11, withSpans.rows)
    }

    @Test
    fun `the item 6 limits are measured from the column axis`() {
        val out = engine.outerSectionRows(
            1500.0, 219.0, 105.0, 400.0, 400.0, 1.0, rootF, 400.0, 400.0, ColumnPosition.INTERIOR, null, 8000.0, 8000.0
        )
        assertEquals(8000.0 / 6.0, out.minReachMm!!, 1e-9)
        assertEquals(8000.0 / 4.0, out.maxReachMm!!, 1e-9)
        assertEquals(200.0 + 11 * 105.0, out.reachMm, 1e-9)
    }

    @Test
    fun `a panel where L over 6 of the long bay exceeds L over 4 of the short bay still reports both`() {
        // 13000 x 8000: the minimum is 2166.7 mm from the axis, the maximum is 2000 mm, so the printed limits cannot
        // both hold. The count follows the minimum, n = 19 (2195 mm), and both numbers stay on the object.
        val out = engine.outerSectionRows(
            1500.0, 219.0, 105.0, 400.0, 400.0, 1.0, rootF, 400.0, 400.0, ColumnPosition.INTERIOR, null, 13000.0, 8000.0
        )
        assertTrue("minimum ${out.minReachMm} must exceed maximum ${out.maxReachMm}", out.minReachMm!! > out.maxReachMm!!)
        assertEquals(19, out.rows)
        assertEquals(200.0 + 19 * 105.0, out.reachMm, 1e-9)
        assertTrue("the provided extension must be past the maximum here", out.reachMm > out.maxReachMm!!)
    }

    @Test
    fun `the stud row carries the item 6 datum and both limits`() {
        val r = engine.design(FlatSlabInput(panelType = PanelType.EDGE, lx = 7500.0, ly = 7500.0, edgeOffsetMm = 50.0))
        val line = r.codeNotes.firstOrNull { it.contains("L/6") }
        assertNotNull("the stud row carries the item 6 limits", line)
        assertTrue("minimum and maximum on the row: $line", line!!.contains("L/6") && line.contains("L/4"))
        assertTrue("the datum is printed on the row: $line",
            line.contains("column axis") || line.contains("محور العمود"))
        assertTrue("the clause is named on the row: $line", line.contains("4-2-2-3"))
    }

    @Test
    fun `a low demand keeps the two row minimum in every position`() {
        // 4-2-2-3 item 6: the shear reinforcement shall not be fewer than two rows.
        assertEquals(2, rows(400.0, ColumnPosition.EDGE, 0.0))
        assertEquals(2, rows(400.0, ColumnPosition.CORNER, 0.0))
    }

    @Test
    fun `a demand no row count can meet returns the cap count with its own perimeter`() {
        // Vu = 20000 kN is above every outline the loop can build, so it runs to the cap. The count and the outline
        // must come from the same iteration: 60 rows with the n = 60 perimeter (La = 6300, Vs = 6609.5,
        // bo = 4 sqrt2 Vs = 37390.6 mm), never 60 rows judged on the n = 59 perimeter (36797.1 mm).
        val out = engine.outerSectionRows(
            20000.0, 219.0, 105.0, 400.0, 400.0, 1.0, rootF, 400.0, 400.0, ColumnPosition.INTERIOR, null
        )
        assertEquals(60, out.rows)
        val vs = 200.0 + 60 * 105.0 + 219.0 / 2.0
        assertEquals(4.0 * Math.sqrt(2.0) * vs, out.boMm, 1e-6)
    }

    @Test
    fun `an edge panel that needs studs gets an outer section and the assumption printed`() {
        // 7.5 x 7.5 m panel, 250 mm, 400 mm column: Q = 16.35 x 56.25 x 0.5 = 459.8 kN, beta 1.30 -> Vu = 597.8 kN
        // against Vc = 1.4132 x 1638 x 219 / 1000 = 506.9 kN, so studs are designed and the outer section is built.
        val r = engine.design(FlatSlabInput(panelType = PanelType.EDGE, lx = 7500.0, ly = 7500.0, edgeOffsetMm = 50.0))
        assertNotNull(r.punchingReinforcement)
        assertTrue("studs ${r.punchingReinforcement!!.bars}", r.punchingReinforcement!!.bars > 0)
        assertTrue("the outer section is named on the row", r.codeNotes.any { it.contains("4-2-2-3") })
    }

    @Test
    fun `the quarter-span cap binds on a short panel and the numbers it prints are the ones checked`() {
        // 1640 x 1600 panel, 400 column, s = 105, the two-row minimum: 200 + 2 x 105 = 410 mm from the column axis
        // against a cap of 1600/4 = 400, so the extent is past the cap and the design is refused, not trimmed.
        val short = engine.studZoneQuarterSpan(2, 105.0, 400.0, 400.0, 1640.0, 1600.0)
        assertTrue(short.pastCap)
        assertEquals(410.0, short.neededMm, 1e-9)
        assertEquals(400.0, short.capMm, 1e-9)
        assertEquals(1600.0, short.shortSpanMm, 1e-9)
        // The DXF panel: the floor's eight rows reach 1040 mm from the axis against a cap of 6000/4 = 1500, so on
        // that panel the cap is dead and the floor is what sized the zone.
        val dxf = engine.studZoneQuarterSpan(8, 105.0, 400.0, 400.0, 8000.0, 6000.0)
        assertTrue(!dxf.pastCap)
        assertEquals(1040.0, dxf.neededMm, 1e-9)
        assertEquals(1500.0, dxf.capMm, 1e-9)
    }
}
