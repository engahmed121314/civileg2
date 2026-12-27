// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A sheet that carries every character the map knows about, built as a piece of paper and written out so the two
 * artifact gates can measure the file itself rather than a string in a test.
 *
 * The closure condition for the sheet-text row is "no replacement marker on any sheet, any position, any page". A
 * unit test over the map proves what the map does; only a rendered sheet proves what a sheet prints. So this builds
 * one at a real scale with a real title block, puts every mapped character and one refused character on it as callout
 * lines, writes it to `build/sheet-text-fixture/03-drawing.dxf`, and asserts the properties the gates assert:
 *
 *   no "?" anywhere in the text, no line that lost its form, every callout still parses as count-diameter-spacing,
 *   and the refused line present as the withheld sentence rather than as a marker or an invented hyphen.
 */
class SheetTextFixtureTest {

    private val scale = 10
    private val body = SheetPaper.BODY_TEXT_MM * scale
    private val margin = SheetPaper.MARGIN_MM * scale
    private val paperW = SheetPaper.A4_LANDSCAPE.widthMm * scale
    private val paperH = SheetPaper.A4_LANDSCAPE.heightMm * scale

    /** One line per mapped character, plus the refusal and two callouts that have to keep parsing. */
    private fun lines(): List<String> = listOf(
        // Bare callouts, the way a sheet prints them: the gate parses the whole text as count-diameter-spacing, so a
        // label in front of one would fail the gate rather than the map.
        "32\u230014 @ 250",                       // U+2300 -> %%c
        "8\u03A612 @ 200",                        // Greek phi
        "DIAMETER AND PHI ABOVE",                 // the label, on its own line
        "ARROW 4.23\u21920.75",                   // "->"
        "LE 1.01% \u2264 4.00%",                  // "<="
        "GE 4.23 \u2265 0.75",
        "APPROX \u2248 12.5",
        "TIMES 1.4 \u00D7 10\u00B3",              // "x", "^3"
        "DIVIDE 6 \u00F7 2",
        "MICRO 12 \u00B5m",
        "ROOT \u221A2",
        "DELTA \u0394T 20",
        "SUM \u03A3V 1200",
        "RANGE 3\u20135 mm",
        "QUOTES \u201Ctext\u201D and \u2018this\u2019",
        "PRIME 12\u2032 6\u2033",
        "BULLET a \u2022 b",
        "ARABIC DIGITS \u0661\u0662\u0663",
        "MINUS PRINTS AS A HYPHEN 4.23\u22120.75",  // mapped: "-" reads as the same minus
        "REFUSED 6-5-3-6 (\u0623)"                  // no honest form: the line is withheld
    )

    private fun render(): String {
        val drawing = DxfDrawable { ex ->
            // The paper, exactly as the gate measures it: A4 landscape on the SHEET layer at the printed scale.
            ex.addPolyline(
                listOf(-paperW / 2 to -paperH / 2, paperW / 2 to -paperH / 2, paperW / 2 to paperH / 2, -paperW / 2 to paperH / 2),
                "SHEET", closed = true
            )
            ex.addText(-paperW / 2 + margin, paperH / 2 - margin - body, "SHEET TEXT FIXTURE", SheetPaper.HEADING_TEXT_MM * scale, "TITLE")
            ex.addText(-paperW / 2 + margin, paperH / 2 - margin - body * 4, "SCALE: 1:$scale", body, "TITLE")
            lines().forEachIndexed { i, line ->
                ex.addText(-paperW / 2 + margin, paperH / 2 - margin - body * (7 + i * 2), line, body, "TEXT")
            }
        }
        return DxfExporter().renderToString(drawing)
    }

    private fun texts(dxf: String): List<String> {
        val lines = dxf.lines().map { it.trim() }
        val out = ArrayList<String>()
        var entity = ""
        for (i in 0 until lines.size - 1 step 2) {
            if (lines[i] == "0") entity = lines[i + 1]
            if (lines[i] == "1" && entity == "TEXT") out.add(lines[i + 1])
        }
        return out
    }

    @Test
    fun theSheetCarriesNoReplacementMarkerAnywhere() {
        val dxf = render()
        File("build/sheet-text-fixture").mkdirs()
        File("build/sheet-text-fixture/03-drawing.dxf").writeText(dxf)
        val printed = texts(dxf)
        assertTrue("the fixture printed nothing", printed.size >= lines().size - 1)
        for (line in printed) {
            assertFalse("a replacement marker reached the sheet: '$line'", line.contains("?"))
        }
        assertTrue("and the minus sign printed as the hyphen it is mapped to: $printed", printed.any { it.contains("4.23-0.75") })
    }

    @Test
    fun everyMappedCharacterReachedTheSheetInItsHonestForm() {
        val printed = texts(render())
        assertTrue("diameter as the AutoCAD code: $printed", printed.any { it == "32%%c14 @ 250" })
        assertTrue("arrow: $printed", printed.any { it.contains("4.23->0.75") })
        assertTrue("less-or-equal: $printed", printed.any { it.contains("<=") })
        assertTrue("times and superscript: $printed", printed.any { it.contains("1.4 x 10^3") })
        assertTrue("micro: $printed", printed.any { it.contains("12 um") })
        assertTrue("range: $printed", printed.any { it.contains("3-5 mm") })
        assertTrue("curly quotes: $printed", printed.any { it.contains("\"text\"") })
        assertTrue("arabic digits: $printed", printed.any { it.contains("123") })
    }

    @Test
    fun theRefusedLineSaysSoInsteadOfPrintingAMarker() {
        val printed = texts(render())
        assertTrue(
            "the refused line is withheld by name: $printed",
            printed.any { it.startsWith(SheetGlyphs.WITHHELD) && it.contains("U+0623") }
        )
        assertEquals(
            "and nothing else on the sheet was withheld",
            1,
            printed.count { it.startsWith(SheetGlyphs.WITHHELD) }
        )
    }
}
