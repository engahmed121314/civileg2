package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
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

    @Test fun `default page draws every calculated bar and says on the rib row that the shear check has no capacity`() {
        val s = sheet(base)
        assertEquals(4 + 3, circles(s))
        assertTrue(s.contains("4 %%c12 per rib (2 + 2)"))
        assertTrue(s.contains("3 %%c12 per rib"))
        // The row itself carries it: from the RIB X title to the RIB Y title, and no label anywhere on the sheet.
        val ribXRow = s.substringAfter("RIB X:").substringBefore("RIB Y:")
        assertTrue(ribXRow.contains("shear: no capacity computed"))
        assertFalse(s.contains("NOT ASSESSED"))
        assertFalse(s.contains("not assessed"))
        assertTrue(s.contains("REVIEW SHEET, NOT FOR CONSTRUCTION"))
        assertTrue(s.contains("STATUS: FAIL"))
        assertTrue(s.contains("Lx 6000") && s.contains("Ly 7500"))
        assertFalse(s.contains("NaN"))
    }

    @Test fun `changed input changes the sheet and leaves nothing of the old case`() {
        val pass = base.copy(lx = 5000.0, ly = 6250.0, ribHeight = 250.0)
        val s = sheet(pass)
        assertEquals(3 + 2, circles(s))
        assertTrue(s.contains("Lx 5000") && s.contains("Ly 6250"))
        assertFalse(s.contains("Lx 6000"))
        assertFalse(s.contains("no capacity computed"))
        assertFalse(s.contains("4 %%c12 per rib"))
        assertFalse(s.contains("NaN"))
    }

    @Test fun `no rib result means no sheet`() {
        assertNull(WaffleDxfDrawing.build(WaffleSlabInput(), engine.design(WaffleSlabInput())))
        assertNull(WaffleDxfDrawing.build(base.copy(supportCase = SupportCase.ON_COLUMNS), engine.design(base.copy(supportCase = SupportCase.ON_COLUMNS))))
    }
}
