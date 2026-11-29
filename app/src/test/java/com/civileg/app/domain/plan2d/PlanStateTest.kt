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

    @Test fun `non positive span is rejected`() {
        assertThrows(IllegalArgumentException::class.java) { GridSpec(listOf(0.0), listOf(3000.0)) }
    }
}
