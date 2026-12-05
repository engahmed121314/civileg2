package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Test

class PlanStateTest {
    private val col = ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
    private val base = PlanState(grid = GridSpec(listOf(5000.0, 4000.0), listOf(3000.0)), columnTypes = listOf(col))

    @Test fun `grid lines are running sums from zero`() {
        assertEquals(listOf(0.0, 5000.0, 9000.0), base.grid.xLines)
        assertEquals(listOf(0.0, 3000.0), base.grid.yLines)
    }

    @Test fun `place adds once per node and kind, marks follow order`() {
        val s = base.place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)   // duplicate node ignored
            .place(PlanElementKind.COLUMN, "CT1", 2, 1)
        assertEquals(2, s.elements.size)
        assertEquals(listOf("C1", "C2"), s.elements.map { s.markOf(it) })
    }

    @Test fun `place ignores nodes outside the grid and unknown types`() {
        assertEquals(base, base.place(PlanElementKind.COLUMN, "CT1", 3, 0))
        assertEquals(base, base.place(PlanElementKind.COLUMN, "NOPE", 0, 0))
        assertEquals(base, base.place(PlanElementKind.FOOTING, "CT1", 0, 0))
    }

    // --- Footing distribution: the layout the 2D drawing has to show ---

    private val ftg = FootingTypeDef("FT1", "FT1", 800.0, 600.0, 150.0, 300.0, 600.0, 25.0, 400.0, DesignCode.ECP)
    private val ftg2 = FootingTypeDef("FT2", "FT2", 1200.0, 900.0, 200.0, 300.0, 600.0, 25.0, 400.0, DesignCode.ECP)
    private val withTypes = base.copy(footingTypes = listOf(ftg, ftg2))

    private val twoColumns = withTypes
        .place(PlanElementKind.COLUMN, "CT1", 0, 0)
        .place(PlanElementKind.COLUMN, "CT1", 2, 1)

    @Test fun `distribute puts one footing under each column and nothing else`() {
        val s = twoColumns.distributeFootings("FT1")
        assertEquals(4, s.elements.size)
        val footings = s.elements.filter { it.kind == PlanElementKind.FOOTING }
        assertEquals(2, footings.size)
        assertEquals(listOf(0 to 0, 2 to 1), footings.map { it.gridI to it.gridJ })
        assertTrue("every footing is under a column", footings.all { s.hasColumnAt(it.gridI, it.gridJ) })
    }

    @Test fun `distribute is idempotent`() {
        val once = twoColumns.distributeFootings("FT1")
        assertEquals(once, once.distributeFootings("FT1"))
    }

    @Test fun `distribute never places on a node without a column`() {
        val s = twoColumns.distributeFootings("FT1")
        for (f in s.elements.filter { it.kind == PlanElementKind.FOOTING }) {
            assertTrue("footing at ${f.gridI},${f.gridJ} has a column", s.hasColumnAt(f.gridI, f.gridJ))
        }
        // Node (1,0) is a grid intersection with no column: still no footing there.
        assertFalse(s.hasFootingAt(1, 0))
    }

    @Test fun `distribute leaves an existing footing of another type alone`() {
        val placed = twoColumns.place(PlanElementKind.FOOTING, "FT2", 0, 0)
        val s = placed.distributeFootings("FT1")
        val at00 = s.elements.first { it.kind == PlanElementKind.FOOTING && it.gridI == 0 && it.gridJ == 0 }
        assertEquals("the footing already on the node keeps its type", "FT2", at00.typeId)
        assertEquals(2, s.elements.count { it.kind == PlanElementKind.FOOTING })
    }

    @Test fun `distribute refuses a type the user never defined`() {
        assertEquals(twoColumns, twoColumns.distributeFootings("FT9"))
    }

    @Test fun `marks stay unique and ids keep advancing after distribution`() {
        val s = twoColumns.distributeFootings("FT1")
        val marks = s.elements.map { s.markOf(it) }
        assertEquals(marks.size, marks.distinct().size)
        val next = s.place(PlanElementKind.COLUMN, "CT1", 1, 0)
        assertEquals("a new element takes the next id", s.nextId, next.elements.last().id)
    }

    @Test fun `columnsWithoutFooting names exactly the columns that have none`() {
        val placed = twoColumns.place(PlanElementKind.FOOTING, "FT1", 0, 0)
        assertEquals(listOf(2 to 1), placed.columnsWithoutFooting().map { it.gridI to it.gridJ })
        assertTrue(placed.distributeFootings("FT1").columnsWithoutFooting().isEmpty())
    }

    // --- Column fill ---

    @Test fun `fillColumns places a column on every intersection`() {
        val s = withTypes.fillColumns("CT1")
        assertEquals(6, s.elements.size)   // 3 x 2 nodes
        for (i in 0..2) for (j in 0..1) assertTrue("node $i,$j", s.hasColumnAt(i, j))
    }

    @Test fun `fillColumns is idempotent and keeps what is already placed`() {
        val placed = twoColumns.place(PlanElementKind.FOOTING, "FT1", 0, 0)
        val s = placed.fillColumns("CT1")
        assertEquals(s, s.fillColumns("CT1"))
        assertEquals("the footing survives the fill", 1, s.elements.count { it.kind == PlanElementKind.FOOTING })
        assertEquals(6, s.elements.count { it.kind == PlanElementKind.COLUMN })
    }

    @Test fun `fillColumns refuses a type the user never defined`() {
        assertEquals(withTypes, withTypes.fillColumns("CT9"))
    }

    @Test fun `fill then distribute covers the whole layout`() {
        val s = withTypes.fillColumns("CT1").distributeFootings("FT1")
        assertEquals(12, s.elements.size)
        assertTrue(s.columnsWithoutFooting().isEmpty())
    }

    @Test fun `non positive span is rejected`() {
        assertThrows(IllegalArgumentException::class.java) { GridSpec(listOf(0.0), listOf(3000.0)) }
    }

    @Test
    fun `a placed footprint keeps its end node and its design link`() {
        val col = ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
        val base = PlanState(grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0)), columnTypes = listOf(col))
        // A single node still goes through place(), so nothing about columns changes.
        val point = base.place(PlanElementKind.COLUMN, "CT1", 1, 0)
        assertTrue(point.elements.single().isPoint)
        assertEquals(1, point.elements.single().toI)
        // A run from one node to another keeps both ends and can carry the design it is drawn from.
        val run = base.placeFootprint(PlanElementKind.COLUMN, "CT1", 0, 0, 2, 0, designId = 77L)
        val e = run.elements.single()
        assertFalse(e.isPoint)
        assertEquals(0, e.gridI)
        assertEquals(2, e.toI)
        assertEquals(77L, e.designId)
        assertEquals("C1", run.markOf(e))
        // The same footprint twice is refused rather than stacked.
        assertEquals(1, run.placeFootprint(PlanElementKind.COLUMN, "CT1", 1, 0, 2, 0).elements.size)
        // An unknown type is refused.
        assertEquals(0, base.placeFootprint(PlanElementKind.COLUMN, "NOPE", 0, 0, 1, 0).elements.size)
    }
}
