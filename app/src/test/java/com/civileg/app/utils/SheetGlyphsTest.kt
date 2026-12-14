package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sheet's text, checked for what the printed page has to carry.
 *
 * The callout pattern below is the same expression tools/ci/check-sheet-glyphs.py uses on the exported PDF, so a
 * string that passes here passes the checker for the same reason, and neither can drift from the other unnoticed.
 */
class SheetGlyphsTest {

    private val callout = Regex("^(\\d{1,3})[\u00D8\u03A6\u03C6\u2300](\\d{1,2})\\s*@\\s*(\\d{1,3})(\\s*mm)?$")

    @Test
    fun `a tie callout carries count, diameter and spacing`() {
        // What ElementDxfDrawings.columnSheet prints on the elevation: nTies, tie diameter, tie spacing.
        val printed = SheetGlyphs.forSheet("17\u00D810 @ 180").text
        val m = callout.matchEntire(printed)
        assertTrue("a tie callout must parse on the sheet: $printed", m != null)
        assertEquals("17", m!!.groupValues[1])
        assertEquals("10", m.groupValues[2])
        assertEquals("180", m.groupValues[3])
    }

    @Test
    fun `the symbols the sheet prints are kept`() {
        // Embedded IBM Plex Sans carries these; nothing may rewrite them.
        val line = "As = 1.01% \u2264 4.00% \u00D7 10\u00B3 \u00B7 \u03C1 = 1.01% \u00B1 2 \u00B0"
        assertEquals(line, SheetGlyphs.forSheet(line).text)
    }

    @Test
    fun `the diameter glyph the font does not carry becomes the one it does`() {
        assertEquals("8\u00D812", SheetGlyphs.forSheet("8\u230012").text)
        assertEquals("8\u00D812", SheetGlyphs.forSheet("8\u03A612").text)
        assertEquals("8\u00D812", SheetGlyphs.forSheet("8\u03C612").text)
    }

    @Test
    fun `a control byte is reported, never printed`() {
        val converted = SheetGlyphs.forSheet("ECP 203 \u0007 300.0x300.0mm")
        assertEquals("ECP 203 ? 300.0x300.0mm", converted.text)
        assertEquals(listOf('\u0007'), converted.replaced)
    }

    @Test
    fun `a bilingual sentence prints its English side`() {
        val bilingual = "The end condition was not entered. / \u062D\u0627\u0644\u0629 \u0627\u0644\u0637\u0631\u0641\u064A\u0646 \u0644\u0645 \u062A\u064F\u062F\u062E\u0644."
        assertEquals("The end condition was not entered.", SheetGlyphs.englishOnly(bilingual))
    }

    @Test
    fun `a sentence with no English side prints nothing here`() {
        // The caller prints its own row instead; Arabic prose on an English sheet is the defect, not the fallback.
        assertNull(SheetGlyphs.englishOnly("\u0644\u0645 \u064A\u062A\u0645 \u0641\u062D\u0635 \u0646\u062D\u0627\u0641\u0629 \u0647\u0630\u0627 \u0627\u0644\u0639\u0645\u0648\u062F."))
        assertEquals("English only", SheetGlyphs.englishOnly("English only"))
    }
}
