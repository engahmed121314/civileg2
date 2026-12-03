package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import org.junit.Assert.*
import org.junit.Test

class PlanDxfBuilderTest {
    private fun state(): PlanState {
        val col = ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
        val ftg = FootingTypeDef("FT1", "FT1", 1200.0, 850.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)
        return PlanState(grid = GridSpec(listOf(5000.0), listOf(4000.0)), columnTypes = listOf(col), footingTypes = listOf(ftg))
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.COLUMN, "CT1", 1, 1)
            .place(PlanElementKind.FOOTING, "FT1", 0, 0)
    }

    private fun render(): String {
        val b = PlanDxfBuilder(state(), mapOf("CT1" to (300.0 to 600.0)), mapOf("FT1" to (1800.0 to 1800.0)))
        return DxfExporter().renderToString(b)
    }

    @Test fun `output has the plan layers and marks`() {
        val dxf = render()
        listOf("GRID", "COLUMNS", "FOOTINGS", "DIMS").forEach { assertTrue("missing layer $it", dxf.contains(it)) }
        assertTrue(dxf.contains("C1 300x600"))
        assertTrue(dxf.contains("C2 300x600"))
        assertTrue(dxf.contains("F1 1800x1800"))
    }

    @Test fun `two columns and one footing give three element polylines plus the sheet frame`() {
        val dxf = render()
        val layers = Regex("LWPOLYLINE\\n(?:[0-9]+\\n[^\\n]*\\n)*?8\\n(\\w+)").findAll(dxf).map { it.groupValues[1] }.toList()
        assertEquals(3, layers.count { it == "COLUMNS" || it == "FOOTINGS" })
        assertTrue("missing sheet frame", layers.contains("SHEET"))
        assertTrue("missing title block", layers.contains("TITLE"))
    }

    @Test fun `dxf is ascii only`() {
        assertTrue(render().all { it.code < 128 })
    }
}
