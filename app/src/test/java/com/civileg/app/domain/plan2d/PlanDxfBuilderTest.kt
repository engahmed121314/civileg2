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

    /** Every TEXT entity in the file as (text, x to y), read the way a viewer reads it. */
    private fun texts(dxf: String): List<Pair<String, Pair<Double, Double>>> {
        val lines = dxf.lines()
        val out = ArrayList<Pair<String, Pair<Double, Double>>>()
        var i = 0
        while (i + 1 < lines.size) {
            if (lines[i] == "0" && lines[i + 1] == "TEXT") {
                var x = 0.0; var y = 0.0; var t = ""
                var j = i + 2
                while (j + 1 < lines.size && lines[j] != "0") {
                    when (lines[j]) {
                        "10" -> x = lines[j + 1].toDouble()
                        "20" -> y = lines[j + 1].toDouble()
                        "1" -> t = lines[j + 1]
                    }
                    j += 2
                }
                out += t to (x to y)
                i = j
            } else i++
        }
        return out
    }

    private fun threeByThree(): PlanState {
        val col = ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
        val ftg = FootingTypeDef("FT1", "FT1", 1200.0, 850.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)
        return PlanState(
            grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)),
            columnTypes = listOf(col), footingTypes = listOf(ftg)
        ).fillColumns("CT1").distributeFootings("FT1")
    }

    @Test fun `every axis label is drawn on both ends of its axis`() {
        val dxf = DxfExporter().renderToString(
            PlanDxfBuilder(threeByThree(), mapOf("CT1" to (300.0 to 600.0)), mapOf("FT1" to (1800.0 to 1800.0)))
        )
        val all = texts(dxf)
        for (t in listOf("A", "B", "C", "1", "2", "3")) {
            assertEquals("axis label $t must appear on both ends", 2, all.count { it.first == t })
        }
        // One above the grid top (8000) and one below the grid bottom (0).
        val letters = all.filter { it.first == "A" }.map { it.second.second }
        assertEquals(2, letters.size)
        assertTrue("A must be above and below the grid: $letters", letters.max() > 8000.0 && letters.min() < 0.0)
        val numbers = all.filter { it.first == "1" }.map { it.second.first }
        assertEquals(2, numbers.size)
        assertTrue("1 must be left and right of the grid: $numbers", numbers.max() > 10000.0 && numbers.min() < 0.0)
    }

    @Test fun `a column standing without a footing is named on the sheet`() {
        // The base fixture places a footing at (0,0) only, so C2 stands alone.
        assertTrue(render().contains("COLUMNS WITHOUT A FOOTING: C2"))
        val complete = state().place(PlanElementKind.FOOTING, "FT1", 1, 1)
        val dxf = DxfExporter().renderToString(
            PlanDxfBuilder(complete, mapOf("CT1" to (300.0 to 600.0)), mapOf("FT1" to (1800.0 to 1800.0)))
        )
        assertFalse("a fully footed plan needs no such note", dxf.contains("COLUMNS WITHOUT A FOOTING"))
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

    @Test fun `legend lists placed types with marks sizes and counts`() {
        val dxf = render()
        assertTrue(dxf.contains("LEGEND"))
        assertTrue(dxf.contains("CT1 (C1, C2): 300x600, 2 OFF"))
        assertTrue(dxf.contains("FT1 (F1): 1800x1800, 1 OFF"))
    }

    @Test fun `legend sits above the title and the tallest element`() {
        // A tall footing at the top-right node used to overprint the legend at its old fixed position.
        val tall = FootingTypeDef("FT9", "FT9", 1200.0, 850.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)
        val s = state().copy(footingTypes = state().footingTypes + tall).place(PlanElementKind.FOOTING, "FT9", 1, 1)
        val dxf = DxfExporter().renderToString(
            PlanDxfBuilder(s, mapOf("CT1" to (300.0 to 600.0)), mapOf("FT1" to (1800.0 to 1800.0), "FT9" to (4200.0 to 4200.0)))
        )
        fun textY(text: String): Double {
            val m = Regex("""20\n(-?[\d.]+)\n30\n0\n40\n[\d.]+\n1\n""" + Regex.escape(text) + """\n""").find(dxf)
            assertNotNull("text not found: $text", m)
            return m!!.groupValues[1].toDouble()
        }
        // Grid top is 4000; the footing top edge reaches 4000 + 2100 = 6100, the title baseline is 6000.
        assertTrue(textY("LEGEND") > 6100.0 + 300.0)
        assertTrue(textY("LEGEND") > textY("PLAN - COLUMNS AND FOOTINGS"))
    }

    @Test fun `element whose design failed gets a cross and no rectangle`() {
        val ft2 = FootingTypeDef("FT2", "FT2", 900.0, 600.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)
        val s = state().copy(footingTypes = state().footingTypes + ft2).place(PlanElementKind.FOOTING, "FT2", 1, 1)
        // No size for FT2: its design call failed.
        val dxf = DxfExporter().renderToString(
            PlanDxfBuilder(s, mapOf("CT1" to (300.0 to 600.0)), mapOf("FT1" to (1800.0 to 1800.0)))
        )
        assertTrue(dxf.contains("F2 DESIGN FAILED"))
        assertTrue(dxf.contains("FAILED"))
        // The failed footing adds no rectangle: the element layers still carry exactly three polylines
        // (2 columns + FT1). The v3 cross marker (commit 6f92a1b5) is two LINE entities on the FAILED
        // layer, not polylines; the raw LWPOLYLINE count of 5 is 3 elements + the SHEET border + the
        // TITLE block. The old count-3 expectation forgot the frame and was born red in v3.
        val layers = Regex("LWPOLYLINE\\n(?:[0-9]+\\n[^\\n]*\\n)*?8\\n(\\w+)").findAll(dxf).map { it.groupValues[1] }.toList()
        assertEquals(3, layers.count { it == "COLUMNS" || it == "FOOTINGS" })
        assertEquals(5, Regex("LWPOLYLINE").findAll(dxf).count())
        assertEquals(2, Regex("0\nLINE\n(?:[0-9]+\n[^\n]*\n)*?8\nFAILED").findAll(dxf).count())
        // The legend names the failed type without inventing a size.
        assertTrue(dxf.contains("FT2 (F2): DESIGN FAILED, 1 OFF"))
    }

    @Test fun `unconfirmed design is labelled and drawn on its own layer`() {
        val dxf = DxfExporter().renderToString(
            PlanDxfBuilder(state(), mapOf("CT1" to (300.0 to 600.0)), mapOf("FT1" to (1800.0 to 1800.0)),
                unconfirmedMarks = setOf("F1"))
        )
        assertTrue(dxf.contains("F1 1800x1800 NOT CONFIRMED"))
        assertTrue(dxf.contains("UNCONFIRMED"))
    }

    @Test fun `long footing label moves above the footing, short one stays below`() {
        // Two footings of the same 1800x1800 type: the plain label fits below; the NOT CONFIRMED
        // label would reach the footing's vertical dimension line at x = 1400, so it moves above.
        val s = state().place(PlanElementKind.FOOTING, "FT1", 1, 1)
        val dxf = DxfExporter().renderToString(
            PlanDxfBuilder(s, mapOf("CT1" to (300.0 to 600.0)), mapOf("FT1" to (1800.0 to 1800.0)),
                unconfirmedMarks = setOf("F1"))
        )
        fun textY(text: String): Double {
            val m = Regex("""20\n(-?[\d.]+)\n30\n0\n40\n[\d.]+\n1\n""" + Regex.escape(text) + """\n""").find(dxf)
            assertNotNull("text not found: $text", m)
            return m!!.groupValues[1].toDouble()
        }
        assertEquals(1000.0, textY("F1 1800x1800 NOT CONFIRMED"), 0.001)  // above: 0 + 900 + 100
        assertEquals(2900.0, textY("F2 1800x1800"), 0.001)                // below: 4000 - 900 - 200
    }

    @Test fun `the sheet counts the footing marks it wrote and says none are left off`() {
        val dxf = render()
        assertTrue(
            "missing the footing marks line",
            dxf.contains("FOOTING MARKS ON THIS SHEET: 1 WRITTEN, 0 LEFT OFF: EVERY FOOTING CARRIES ITS MARK.")
        )
    }
}
