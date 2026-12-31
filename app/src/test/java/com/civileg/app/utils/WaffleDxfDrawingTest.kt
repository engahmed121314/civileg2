package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.aci.ACIWaffleSlabDesign
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign
import com.civileg.app.domain.drawing.SheetPaper
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The waffle review sheet follows the calculation: bars, rows, d, status and dimensions change with the input, and nothing stale or invented is drawn. */
class WaffleDxfDrawingTest {
    private val engine = ECPWaffleSlabDesign()
    private val base = WaffleSlabInput(supportCase = SupportCase.ON_BEAMS)

    private fun sheet(input: WaffleSlabInput): String {
        val d = WaffleDxfDrawing.build(input, engine.design(input))
        assertNotNull(d)
        return DxfExporter().renderToString(d!!)
    }

    private fun circles(s: String) = Regex("\nCIRCLE\n").findAll(s).count()

    @Test fun `row centres sit on the steel centroid the calculation used`() {
        // h 300, d 250.5, 12 mm bars in 2 rows (2 + 2): centroid 49.5 from the soffit, pitch 37, rows at 31 and 68.
        val rows = WaffleDxfDrawing.rowCentresFromSoffit(300.0, 250.5, 12, listOf(2, 2))
        assertEquals(31.0, rows[0], 1e-9)
        assertEquals(68.0, rows[1], 1e-9)
        assertEquals(300.0 - 250.5, (2 * rows[0] + 2 * rows[1]) / 4.0, 1e-9)
        assertTrue(WaffleDxfDrawing.rowCentresFromSoffit(300.0, 0.0, 12, listOf(2)).isEmpty())
    }

    @Test fun `an upper row of two sits above the outer bars of the row below`() {
        val xs = WaffleDxfDrawing.barXPositions(150.0, 12, listOf(3, 2))
        assertEquals(xs[0].first(), xs[1].first(), 1e-9)
        assertEquals(xs[0].last(), xs[1].last(), 1e-9)
    }

    @Test fun `default page draws every calculated bar and says the shear row did not run`() {
        val s = sheet(base)
        assertEquals(2 + 2, circles(s))
        // Both ribs are two dia 16 in one row: the counts and diameters the calculation now issues, drawn as they
        // are. The circle count above is the same statement in geometry, and the text has to appear once per rib.
        assertEquals(2, Regex("2 %%c16 per rib").findAll(s).count())
        assertFalse(s.contains("2 %%c18 per rib"))
        assertTrue(s.contains("shear not computed"))
        assertFalse(s.contains("NOT ASSESSED"))
        assertTrue(s.contains("REVIEW SHEET, NOT FOR CONSTRUCTION"))
        assertTrue(s.contains("STATUS: FAIL"))
        assertTrue(s.contains("Lx 6000") && s.contains("Ly 7500"))
        assertFalse(s.contains("NaN"))
    }

    @Test fun `changed input changes the sheet and leaves nothing of the old case`() {
        val pass = base.copy(lx = 5000.0, ly = 6250.0, ribHeight = 250.0)
        val s = sheet(pass)
        assertEquals(2 + 2, circles(s))
        assertTrue(s.contains("Lx 5000") && s.contains("Ly 6250"))
        assertFalse(s.contains("Lx 6000"))
        assertFalse(s.contains("shear not computed"))
        assertFalse(s.contains("4 %%c12 per rib"))
        assertFalse(s.contains("NaN"))
    }

    @Test fun `no rib result means no sheet`() {
        assertNull(WaffleDxfDrawing.build(WaffleSlabInput(), engine.design(WaffleSlabInput())))
        assertNull(WaffleDxfDrawing.build(base.copy(supportCase = SupportCase.ON_COLUMNS), engine.design(base.copy(supportCase = SupportCase.ON_COLUMNS))))
    }

    @Test fun `a page that designs no rib still gets a sheet, and the sheet says the rib steel is not calculated`() {
        val sbcInput = base.copy(designCode = DesignCode.SBC)
        val sbc = SBCWaffleSlabDesign().design(sbcInput)
        val reason = sbc.ribDesignNotComputedReason
        assertNotNull("the SBC result must carry the reason its page designs no rib, got null", reason)
        assertTrue("the reason must name SBC 304, got: $reason", reason!!.contains("SBC 304"))
        assertNull("an SBC result designs no rib, so ribDesign must stay null, got ${sbc.ribDesign}", sbc.ribDesign)

        val sheet = WaffleDxfDrawing.build(sbcInput, sbc)
        assertNotNull("an SBC result must still produce a sheet that states the rib steel is not calculated, got null", sheet)
        val s = DxfExporter().renderToString(sheet!!)
        assertTrue("the rib section must say the rib steel is not calculated, got no such line on the sheet", s.contains("RIB STEEL NOT CALCULATED"))
        assertTrue("the schedule must carry the same statement, got no 'RIB X: not calculated' line", s.contains("RIB X: not calculated"))
        assertTrue("the notes must carry the reason, got no 'not calculated - ' line", s.contains("not calculated - "))
        assertFalse("the sheet must not fall back to the old NOT ASSESSED wording", s.contains("NOT ASSESSED"))
        assertFalse("the sheet must not print NaN", s.contains("NaN"))

        val aciReason = ACIWaffleSlabDesign().design(base.copy(designCode = DesignCode.ACI)).ribDesignNotComputedReason
        assertTrue("the ACI reason must name ACI 318, got: $aciReason", aciReason!!.contains("ACI 318"))
        assertNull("a refused ECP case must still produce no sheet", WaffleDxfDrawing.build(WaffleSlabInput(), engine.design(WaffleSlabInput())))
    }

    @Test fun `the rib sentence names the analysis that is missing, not only the absence`() {
        val sbc = SBCWaffleSlabDesign().design(base.copy(designCode = DesignCode.SBC))
        val reason = sbc.ribDesignNotComputedReason ?: ""
        assertTrue("the reason must name 8.10, got: $reason", reason.contains("8.10"))
        assertTrue("the reason must name 8.11, got: $reason", reason.contains("8.11"))
        assertFalse("the reason must not promise the design is coming, got: $reason", reason.contains("will"))
        assertTrue("the notes must name the clauses that would govern the rib, 6.3.2.1 and 8.8.1.5, got: ${sbc.codeNotes}",
            sbc.codeNotes.any { it.contains("6.3.2.1") && it.contains("8.8.1.5") })

        // 8.8.1.8: outside the geometry limits the code requires slabs and beams, and the page says so rather than only failing a check.
        val narrow = SBCWaffleSlabDesign().design(base.copy(designCode = DesignCode.SBC, ribWidth = 90.0))
        assertTrue("a rib narrower than the 8.8.1.2 minimum must add the 8.8.1.8 sentence, got: ${narrow.warnings}",
            narrow.warnings.any { it.contains("8.8.1.8") })
        val inside = SBCWaffleSlabDesign().design(base.copy(designCode = DesignCode.SBC))
        assertFalse("a section inside the limits must not carry the 8.8.1.8 sentence, got: ${inside.warnings}",
            inside.warnings.any { it.contains("8.8.1.8") })
    }

    /** Every TEXT entity on the sheet: the string and the height it prints at, in model millimetres. */
    private fun textsWithHeights(dxf: String): List<Pair<String, Double>> {
        val out = ArrayList<Pair<String, Double>>()
        val lines = dxf.replace("\r\n", "\n").split('\n')
        var entity = ""
        var h = 0.0
        var text = ""
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val value = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> {
                    if ((entity == "TEXT" || entity == "MTEXT") && text.isNotEmpty()) out.add(text to h)
                    entity = value; h = 0.0; text = ""
                }
                "40" -> h = value.toDoubleOrNull() ?: 0.0
                "1" -> text = value
            }
        }
        return out
    }

    /** The drawing extent the DXF header declares: minX, minY, maxX, maxY. */
    private fun extent(dxf: String): DoubleArray {
        val tokens = dxf.replace("\r\n", "\n").split('\n').map { it.trim() }
        fun after(name: String, code: String): Double {
            val at = tokens.indexOf(name)
            require(at >= 0) { "$name is in the header" }
            var i = at + 1
            while (i + 1 < tokens.size) {
                if (tokens[i] == code) return tokens[i + 1].toDouble()
                i += 2
            }
            return Double.NaN
        }
        return doubleArrayOf(
            after("\$EXTMIN", "10"), after("\$EXTMIN", "20"),
            after("\$EXTMAX", "10"), after("\$EXTMAX", "20")
        )
    }

    /**
     * The frame is the paper's and the notes are the band's, and neither is the builder's own.
     *
     * The sheet used to call addSheetFrame, which drew a border sized to the drawing and a title block of its own, and
     * to wrap and stack its notes by hand at a fraction of the drawing's size. Every string above still appears either
     * way, so nothing in this file pinned the frame: the swap to the shared paper could be reverted and every test
     * would still pass. These two assertions are what notice that.
     *
     * The first is the border: the shared paper draws it at the paper's own edges, so the DXF's declared extent is the
     * paper at the stated scale - 420 by 297 millimetres times the denominator. A private frame sized to the content
     * gives a different rectangle, whatever the content is. It asserts the extent the exporter DECLARES, which is
     * computed from everything the sheet emits, so a failure here is one of two things and the message names both: a
     * frame that is not the paper's, or an extent that is not the frame's - an exporter convention that declares more
     * than the border, which is a different defect in a different place.
     *
     * The second is the band: the shared paper prints the notes at the paper's body height, which at the stated scale
     * is 2.5 millimetres times the denominator. The builder printed them at th * 0.7 of a height that was itself a
     * fraction of the drawing, which on this sheet was about a fifth of that.
     */
    @Test fun `the frame is the paper and the notes are the band's`() {
        val s = sheet(base)
        val scale = textsWithHeights(s).firstOrNull { it.first.startsWith("SCALE: 1:") }
            ?.first?.removePrefix("SCALE: 1:")?.trim()?.toIntOrNull()
        assertNotNull("the sheet states its scale", scale)
        val n = scale ?: return
        val e = extent(s)
        assertEquals(
            "the frame is the paper's width at 1:$n",
            SheetPaper.SHEET.widthMm * n, e[2] - e[0], 0.5 * n
        )
        assertEquals(
            "the frame is the paper's height at 1:$n",
            SheetPaper.SHEET.heightMm * n, e[3] - e[1], 0.5 * n
        )
        val note = textsWithHeights(s).firstOrNull { it.first.startsWith("STATUS:") }
        assertNotNull("the status note is on the sheet", note)
        assertEquals(
            "the band draws the notes at the paper's body height",
            SheetPaper.BODY_TEXT_MM * n, note!!.second, 0.01 * n
        )
    }
}
