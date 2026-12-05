package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlanRemovalTest {

    private val col = ColumnTypeDef("CT1", "COL 300x600", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
    private val ftg = FootingTypeDef("FT1", "FTG 2200", 800.0, 600.0, 150.0, 300.0, 600.0, 25.0, 400.0, DesignCode.ECP)

    @Test
    fun `removing a placed element takes that element and nothing else`() {
        val plan = PlanState(
            grid = GridSpec(listOf(5000.0, 4000.0), listOf(3000.0)),
            columnTypes = listOf(col),
            footingTypes = listOf(ftg)
        )
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.FOOTING, "FT1", 0, 0)
            .place(PlanElementKind.COLUMN, "CT1", 1, 0)
        val footing = plan.elements.first { it.kind == PlanElementKind.FOOTING }
        val withDesign = plan.copy(elements = plan.elements.map { if (it.id == footing.id) it.copy(designId = 42L) else it })

        val after = withDesign.remove(footing.id)

        assertEquals(2, after.elements.size)
        assertNull(after.elements.firstOrNull { it.id == footing.id })
        assertEquals(withDesign.columnTypes, after.columnTypes)
        assertEquals(withDesign.footingTypes, after.footingTypes)
        assertEquals(withDesign.grid, after.grid)
        assertEquals(0, after.elements.count { it.designId != null })
    }

    @Test
    fun `marks close up after a removal, so the plan has no gap`() {
        val plan = PlanState(
            grid = GridSpec(listOf(5000.0, 4000.0), listOf(3000.0)),
            columnTypes = listOf(col),
            footingTypes = listOf(ftg)
        )
            .place(PlanElementKind.FOOTING, "FT1", 0, 0)
            .place(PlanElementKind.FOOTING, "FT1", 1, 0)
        val first = plan.elements.first()
        val after = plan.remove(first.id)
        assertEquals(listOf("F1"), after.elements.map { after.markOf(it) })
    }
}
