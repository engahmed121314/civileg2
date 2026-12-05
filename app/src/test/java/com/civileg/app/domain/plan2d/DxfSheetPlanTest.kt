package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The exported file, read back. These tests run on a real DXF string produced by the real exporter,
 * so what they check is what a viewer would see in the file the app writes.
 */
class DxfSheetPlanTest {

    private fun state(): PlanState {
        val col = ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
        val ftg = FootingTypeDef("FT1", "FT1", 1200.0, 850.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)
        return PlanState(
            grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0)),
            columnTypes = listOf(col), footingTypes = listOf(ftg)
        ).fillColumns("CT1").distributeFootings("FT1")
    }

    private fun sheet(): DxfSheetPlan.Sheet {
        val dxf = DxfExporter().renderToString(
            PlanDxfBuilder(state(), mapOf("CT1" to (300.0 to 600.0)), mapOf("FT1" to (1800.0 to 1800.0)))
        )
        return DxfSheetPlan.of(dxf)
    }

    @Test
    fun `every column and every footing comes back as a closed outline`() {
        val sh = sheet()
        // A 3 by 2 grid: three lines each way, so six nodes, six columns, six footings under them.
        assertEquals(6, sh.onLayer("COLUMNS").size)
        assertEquals(6, sh.onLayer("FOOTINGS").size)
        assertTrue("outlines must be closed", sh.onLayer("COLUMNS").all { it.closed })
        assertTrue("footing outlines must be closed", sh.onLayer("FOOTINGS").all { it.closed })
        assertTrue("an outline is four corners", sh.onLayer("COLUMNS").all { it.points.size == 4 })
    }

    @Test
    fun `grid lines and both-end axis labels come back from the file`() {
        val sh = sheet()
        assertTrue("grid lines missing", sh.linesOnLayer("GRID").isNotEmpty())
        for (t in listOf("A", "B", "C", "1", "2")) {
            assertEquals("axis label $t must be at both ends", 2, sh.countOf(t))
        }
        // The sheet dimensions each bay on one side, as a CAD sheet does: two 5000 bays on X, one 4000 bay
        // on Y, and the overall 10000 outside them.
        assertEquals(2, sh.countOf("5000"))
        // One bay on Y, so its overall dimension carries the same number as the bay itself.
        assertEquals(2, sh.countOf("4000"))
        assertEquals(1, sh.countOf("10000"))
        assertTrue("sheet has no extent", sh.width > 0.0 && sh.height > 0.0)
    }

    @Test
    fun `the element marks are readable from the file`() {
        val sh = sheet()
        for (mark in listOf("C1", "C6", "F1", "F6")) {
            assertTrue("mark $mark not found in the sheet text", sh.texts.any { it.text.startsWith(mark) })
        }
    }
}
