package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which footing the foundations tab puts under which column, and why the answer is never a guess.
 *
 * The failure this guards: a tab that pairs a column with the nearest footing. That shows a design belonging to a
 * different column, and a wrong footing looks like an answer, where "none" is visibly empty.
 */
class PlanFoundationsTest {

    private fun plan(): PlanState = PlanState(
        grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)),
        storeys = listOf(Storey(1, 3000.0, 600.0)),
        columnTypes = listOf(ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)),
        footingTypes = listOf(FootingTypeDef("FT1", "FT1", 1600.0, 1100.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP))
    )

    @Test
    fun `a column pairs with the footing on its own node, with both of its loads`() {
        val s = plan()
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.FOOTING, "FT1", 0, 0)

        val row = s.foundations().single()
        assertEquals("C1", row.columnMark)
        assertTrue(row.hasFooting)
        assertEquals("F1", row.footingMark)
        assertEquals("FT1", row.footingTypeId)
        assertEquals(1600.0, row.loads.first { it.field == LoadField.FOOTING_P }.value, 0.0)
        assertEquals(1100.0, row.loads.first { it.field == LoadField.FOOTING_SERVICE }.value, 0.0)
    }

    @Test
    fun `a column whose node carries no footing says none, and carries no loads`() {
        val s = plan().place(PlanElementKind.COLUMN, "CT1", 0, 0)
        val row = s.foundations().single()

        assertFalse(row.hasFooting)
        assertNull(row.footingElementId)
        assertNull(row.footingMark)
        assertNull(row.footingTypeId)
        assertTrue(row.loads.isEmpty())
    }

    @Test
    fun `a footing at another node is never paired with the column`() {
        val s = plan()
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            // A footing one node away: geometrically the closest thing on the plan, and not this column's footing.
            .place(PlanElementKind.FOOTING, "FT1", 0, 1)

        val row = s.foundations().single()
        assertFalse(row.hasFooting)
    }

    @Test
    fun `each column takes its own node's footing, and a footing with no column is under no column`() {
        val s = plan()
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.COLUMN, "CT1", 1, 1)
            .place(PlanElementKind.FOOTING, "FT1", 0, 0)
            .place(PlanElementKind.FOOTING, "FT1", 1, 1)
            // A footing on a node that carries no column: it belongs to no column and must not appear under one.
            .place(PlanElementKind.FOOTING, "FT1", 1, 0)

        val rows = s.foundations()
        assertEquals(2, rows.size)
        assertEquals("C1", rows[0].columnMark)
        assertTrue(rows[0].hasFooting)
        assertEquals("C2", rows[1].columnMark)
        assertTrue(rows[1].hasFooting)
        // The two columns never share a footing, and the footing on the column-less node is in neither row.
        assertTrue(rows[0].footingElementId != rows[1].footingElementId)
        assertTrue(rows.none { it.footingElementId == s.elements.first { e -> e.kind == PlanElementKind.FOOTING && e.gridJ == 0 && e.gridI == 1 }.id })
    }

    @Test
    fun `the pairing cannot be ambiguous because a node holds one footing, not two`() {
        val s = plan()
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.FOOTING, "FT1", 0, 0)
        val once = s.elements.size
        // A second footing on the same node is refused by place(), so no column can ever face two candidates.
        val twice = s.place(PlanElementKind.FOOTING, "FT1", 0, 0)
        assertSame(s, twice)
        assertEquals(once, twice.elements.size)
    }
}
