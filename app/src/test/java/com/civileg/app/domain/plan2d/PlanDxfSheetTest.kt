package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the exported sheet leaves out, read back from the file the exporter actually writes.
 *
 * The sheet draws what the plan shows: a layer hidden on the page is not drawn, not dimensioned and not listed
 * in the legend, and the sheet says on its face which layer it left out and that the schedule still counts the
 * whole plan. Nothing here reads a second renderer's idea of the sheet: these assertions are made on the DXF
 * text, the way a viewer reads it.
 */
class PlanDxfSheetTest {

    private val col = ColumnTypeDef("CT1", "COL 400x600", 400.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
    private val ftg = FootingTypeDef("FT1", "FTG 2200", 800.0, 600.0, 150.0, 300.0, 600.0, 25.0, 400.0, DesignCode.ECP)
    private val colSizes = mapOf("CT1" to (400.0 to 600.0))
    private val ftgSizes = mapOf("FT1" to (2200.0 to 2200.0))

    /** Two columns and the footing under the first of them: one of each kind, on a two-bay grid. */
    private fun plan(layers: List<PlanLayer> = PlanLayers.defaults()) = PlanState(
        grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0)),
        columnTypes = listOf(col),
        footingTypes = listOf(ftg),
        layers = layers
    ).place(PlanElementKind.COLUMN, "CT1", 0, 0)
        .place(PlanElementKind.COLUMN, "CT1", 1, 0)
        .place(PlanElementKind.FOOTING, "FT1", 0, 0)

    private fun sheet(state: PlanState = plan()): DxfSheetPlan.Sheet =
        DxfSheetPlan.of(DxfExporter().renderToString(PlanDxfBuilder(state, colSizes, ftgSizes)))

    private fun hiding(kind: PlanElementKind): PlanState =
        plan(PlanLayers.withVisibility(PlanLayers.defaults(), kind, false))

    @Test
    fun `every visible element is drawn and listed`() {
        val sh = sheet()
        assertEquals("one closed outline per footing", 1, sh.onLayer("FOOTINGS").size)
        assertEquals("one closed outline per column", 2, sh.onLayer("COLUMNS").size)
        assertTrue(sh.texts.any { it.text == "FTG 2200 (F1): 2200x2200, 1 OFF" })
        assertTrue(sh.texts.any { it.text == "COL 400x600 (C1, C2): 400x600, 2 OFF" })
        assertFalse(
            "nothing is hidden, so the sheet says nothing about hidden layers",
            sh.texts.any { it.text.contains("LAYERS HIDDEN") }
        )
    }

    @Test
    fun `a hidden footing layer is not drawn, not dimensioned and not listed`() {
        val sh = sheet(hiding(PlanElementKind.FOOTING))
        assertEquals("no footing outline", 0, sh.onLayer("FOOTINGS").size)
        assertEquals("no footing dimension", 0, sh.texts.count { it.text == "2200" })
        assertFalse("no legend row for a type that is not on the drawing", sh.texts.any { it.text.startsWith("FTG 2200") })
        assertEquals("the columns are still drawn", 2, sh.onLayer("COLUMNS").size)
        assertTrue(
            "the sheet names the layer it left out and says the schedule is not narrowed with it",
            sh.texts.any { it.text == "LAYERS HIDDEN ON THE PLAN, NOT DRAWN: FOOTINGS. THE SCHEDULE COUNTS THE WHOLE PLAN." }
        )
    }

    @Test
    fun `a hidden column layer is not drawn and the footing stays`() {
        val sh = sheet(hiding(PlanElementKind.COLUMN))
        assertEquals(0, sh.onLayer("COLUMNS").size)
        assertFalse(sh.texts.any { it.text.startsWith("COL 400x600") })
        assertEquals(1, sh.onLayer("FOOTINGS").size)
        assertTrue(sh.texts.any { it.text.startsWith("LAYERS HIDDEN ON THE PLAN, NOT DRAWN: COLUMNS") })
    }

    @Test
    fun `the scope notes are stacked, so no two of them land on one line`() {
        // Every note at once: the two standing scope notes, the hidden layer, and a column standing alone.
        val state = hiding(PlanElementKind.FOOTING).place(PlanElementKind.COLUMN, "CT1", 2, 0)
        val sh = sheet(state)
        val notes = sh.texts.filter {
            it.text.startsWith("FOOTINGS DRAWN CONCENTRIC") || it.text.startsWith("TIE BEAMS NOT SHOWN") ||
                it.text.contains("LAYERS HIDDEN ON THE PLAN") || it.text.startsWith("COLUMNS WITHOUT A FOOTING")
        }
        assertEquals("all four notes are on the sheet", 4, notes.size)
        assertEquals("and each on its own line", 4, notes.map { it.y }.distinct().size)
    }
}
