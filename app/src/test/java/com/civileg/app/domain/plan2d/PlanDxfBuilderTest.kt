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
        listOf("SD-Axes", "SD-Column", "FOOTINGS", "DIMS").forEach { assertTrue("missing layer $it", dxf.contains(it)) }
        assertTrue(dxf.contains("C1 300x600"))
        assertTrue(dxf.contains("C2 300x600"))
        assertTrue(dxf.contains("F1 1800x1800"))
    }

    @Test fun `two columns and one footing give three element polylines plus the sheet frame`() {
        val dxf = render()
        val layers = Regex("LWPOLYLINE\\n(?:[0-9]+\\n[^\\n]*\\n)*?8\\n([^\\n]+)").findAll(dxf).map { it.groupValues[1] }.toList()
        assertEquals(3, layers.count { it == "SD-Column" || it == "FOOTINGS" })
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
        val layers = Regex("LWPOLYLINE\\n(?:[0-9]+\\n[^\\n]*\\n)*?8\\n([^\\n]+)").findAll(dxf).map { it.groupValues[1] }.toList()
        assertEquals(3, layers.count { it == "SD-Column" || it == "FOOTINGS" })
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
        fun textHeight(text: String): Double {
            val m = Regex("""20\n(-?[\d.]+)\n30\n0\n40\n([\d.]+)\n1\n""" + Regex.escape(text) + """\n""").find(dxf)
            assertNotNull("text not found: $text", m)
            return m!!.groupValues[2].toDouble()
        }
        assertEquals(1000.0, textY("F1 1800x1800 NOT CONFIRMED"), 0.001)  // above: 0 + 900 + 100
        // The label below a footing sits one text height and 50 under it, and the text height is the SHEET's now -
        // BODY_TEXT_MM times the scale the fit chose - so the expectation is read off the same file rather than
        // pinned at the 150 the sheet used when it had no scale. Pinning it made this test a test of a constant.
        val h = textHeight("F2 1800x1800")
        assertEquals(4000.0 - 900.0 - h - 50.0, textY("F2 1800x1800"), 0.001)
    }
}
