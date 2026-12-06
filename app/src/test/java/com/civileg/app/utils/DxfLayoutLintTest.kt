package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Runs [DxfLayoutLint] over every sheet in [DxfLintCases]. A failing run prints, per sheet, the two
 * overlapping texts, the text that leaves the border or sits in the title block, or the line that
 * crosses a text, each with layer and coordinates.
 */
class DxfLayoutLintTest {

    @Test
    fun everySampleSheetPassesTheLayoutLint() {
        val report = StringBuilder()
        var total = 0
        for (case in DxfLintCases.all) {
            val dxf = DxfExporter().renderToString(case.build())
            val issues = DxfLayoutLint.lint(dxf)
            total += issues.size
            report.append(DxfLayoutLint.report(case.name, issues))
        }
        assertTrue("DXF layout lint found $total issue(s) in ${DxfLintCases.all.size} sheets:\n$report", total == 0)
    }

    // ---- The lint itself: each check must catch a planted defect and print where it is. ----

    private fun dxf(vararg entities: String): String =
        "0\nSECTION\n2\nENTITIES\n" + entities.joinToString("") + "0\nENDSEC\n0\nEOF\n"

    private fun text(x: Double, y: Double, s: String, h: Double, layer: String = "TEXT", rot: Double = 0.0) =
        "0\nTEXT\n8\n$layer\n10\n$x\n20\n$y\n30\n0\n40\n$h\n1\n$s\n50\n$rot\n"

    private fun line(x1: Double, y1: Double, x2: Double, y2: Double, layer: String) =
        "0\nLINE\n8\n$layer\n10\n$x1\n20\n$y1\n30\n0\n11\n$x2\n21\n$y2\n31\n0\n"

    private fun rect(x0: Double, y0: Double, x1: Double, y1: Double, layer: String) =
        "0\nLWPOLYLINE\n8\n$layer\n90\n4\n70\n1\n10\n$x0\n20\n$y0\n10\n$x1\n20\n$y0\n10\n$x1\n20\n$y1\n10\n$x0\n20\n$y1\n"

    @Test
    fun overlappingTextIsReportedWithBothPositions() {
        val issues = DxfLayoutLint.lint(dxf(text(0.0, 0.0, "BOTTOM 14 x D16", 50.0), text(100.0, 10.0, "TOP 10 x D14", 50.0)))
        assertEquals(1, issues.size)
        assertEquals(DxfLayoutLint.Kind.OVERLAP, issues[0].kind)
        assertTrue(issues[0].message.contains("BOTTOM 14 x D16") && issues[0].message.contains("TOP 10 x D14"))
        assertTrue(issues[0].message.contains("at 0.0,0.0") && issues[0].message.contains("at 100.0,10.0"))
    }

    @Test
    fun textSideBySideAndTextTouchingAreClean() {
        val a = text(0.0, 0.0, "ABCD", 50.0)           // box x 0..124
        val b = text(124.0, 0.0, "EFGH", 50.0)         // starts exactly where a ends
        val c = text(0.0, 50.0, "IJKL", 50.0)          // directly above a
        assertEquals(0, DxfLayoutLint.lint(dxf(a, b, c)).size)
    }

    @Test
    fun cornerClipWithAShortChordIsClean() {
        // A dimension tick clipping a label's corner is not a crossing: the chord through the box is
        // ~5 mm, below the larger of 8 mm and 20% of the crossed dimension (the wall-elevation tick case).
        val t = text(0.0, 0.0, "ABCD", 50.0)          // shrunk box x 14.9..109.1, y 6..44
        val tick = line(0.0, 0.0, 20.0, 8.0, "DIMENSIONS")
        assertEquals(0, DxfLayoutLint.lint(dxf(t, tick)).size)
    }

    @Test
    fun shortLabelFullCrossingIsReported() {
        // A line through a short label flags via the relative term: chord 188 mm >= 20% of the box width.
        val t = text(0.0, 0.0, "LOAD 240", 50.0)      // shrunk box x 29.8..218.2, y 6..44
        val dim = line(0.0, 25.0, 248.0, 25.0, "DIMENSIONS")
        val issues = DxfLayoutLint.lint(dxf(t, dim))
        assertEquals(1, issues.size)
        assertEquals(DxfLayoutLint.Kind.LINE_CROSSES_TEXT, issues[0].kind)
    }

    @Test
    fun longLabelsWithASmallOverlapAreReported() {
        // The per-side slack is capped at 5 mm: two long labels overlapping by 20 mm must not hide behind
        // the 8% share of their own length (the crank-leg label case on the scheduled slab sheet).
        val a = text(0.0, 0.0, "1896.3", 105.0)       // box x 0..390.6
        val b = text(370.6, 0.0, "138.6", 105.0)       // 20 mm into a
        val kinds = DxfLayoutLint.lint(dxf(a, b)).map { it.kind }
        assertEquals(listOf(DxfLayoutLint.Kind.OVERLAP), kinds)
    }

    @Test
    fun textOutsideTheSheetBorderIsReported() {
        val issues = DxfLayoutLint.lint(dxf(rect(0.0, 0.0, 1000.0, 800.0, "SHEET"), text(950.0, 100.0, "OVER THE EDGE", 40.0)))
        assertEquals(1, issues.size)
        assertEquals(DxfLayoutLint.Kind.OUTSIDE_SHEET, issues[0].kind)
        assertTrue(issues[0].message.contains("at 950.0,100.0"))
    }

    @Test
    fun contentTextInsideTheTitleBlockAndTitleTextLeavingItAreReported() {
        val block = rect(600.0, 0.0, 1000.0, 200.0, "TITLE")
        val stray = text(650.0, 100.0, "NOTE", 30.0, "TEXT")
        val tooLong = text(900.0, 20.0, "SUBTITLE THAT RUNS OUT", 30.0, "TITLE")
        val kinds = DxfLayoutLint.lint(dxf(block, stray, tooLong)).map { it.kind }
        assertEquals(2, kinds.count { it == DxfLayoutLint.Kind.TITLE_BLOCK })
    }

    @Test
    fun titleTextCrossingATitleBlockDividerIsReported() {
        val block = rect(0.0, 0.0, 1000.0, 200.0, "TITLE")
        val divider = line(550.0, 0.0, 550.0, 200.0, "TITLE")
        val subtitle = text(300.0, 100.0, "LONG SUBTITLE", 40.0, "TITLE")  // box x 300..300+13*24.8=622
        val issues = DxfLayoutLint.lint(dxf(block, divider, subtitle))
        assertEquals(1, issues.size)
        assertTrue(issues[0].message.contains("line 550.0,0.0 -> 550.0,200.0"))
    }

    @Test
    fun dimensionLineThroughTextIsReportedAndOwnTextAboveItIsNot() {
        val dimLine = line(0.0, 100.0, 1000.0, 100.0, "DIMENSIONS")
        val own = text(450.0, 104.0, "1000", 40.0, "DIMENSIONS")          // sits above the line
        val other = text(600.0, 85.0, "MARK 2 NOTE", 40.0, "TEXT")        // line runs through it
        val issues = DxfLayoutLint.lint(dxf(dimLine, own, other))
        assertEquals(1, issues.size)
        assertEquals(DxfLayoutLint.Kind.LINE_CROSSES_TEXT, issues[0].kind)
        assertTrue(issues[0].message.contains("MARK 2 NOTE") && issues[0].message.contains("line 0.0,100.0 -> 1000.0,100.0"))
    }

    @Test
    fun rotatedTextBoxRunsUpwardAndGlyphCodesCountAsOneGlyph() {
        val box = DxfLayoutLint.textBox(100.0, 50.0, "1000", 20.0, 90.0)
        assertEquals(80.0, box.x0, 1e-9); assertEquals(100.0, box.x1, 1e-9)
        assertEquals(50.0, box.y0, 1e-9); assertEquals(50.0 + 4 * 0.62 * 20.0, box.y1, 1e-9)
        assertEquals(3, DxfLayoutLint.glyphCount("%%c16"))
    }

    // ---- ASCII-only text: the check the retired Python validator was credited with. ----

    @Test
    fun nonAsciiGlyphsInSheetTextAreReported() {
        // DxfExporter spells an Arabic letter it cannot write in ASCII as \U+0645: the file stays
        // ASCII, the drawing does not. Six escapes are six glyphs a viewer draws as Arabic.
        val arabic = text(0.0, 0.0, "\\U+0645\\U+0642\\U+0627\\U+0648\\U+0645\\U+0629 30", 50.0)
        // %%c is the diameter symbol's own spelling and draws one allowed drafting glyph.
        val diameter = text(0.0, 100.0, "MAIN 4%%c16", 50.0)
        val issues = DxfLayoutLint.lint(dxf(arabic, diameter))
        assertEquals(1, issues.size)
        assertEquals(DxfLayoutLint.Kind.NOT_ASCII, issues[0].kind)
        assertTrue(issues[0].message.contains("6 character(s) outside ASCII"))
        assertTrue(issues[0].message.contains("U+0645 at 0"))
        assertTrue(issues[0].message.contains("U+0629 at 35"))
    }

    @Test
    fun aRawNonAsciiCharacterIsReportedAtItsIndex() {
        // Text that reaches the file without going through DxfExporter.ascii(): the raw character is
        // reported where it sits, so the message points at the string that produced it.
        val raw = text(0.0, 0.0, "TIES \u00D816", 50.0)
        val issues = DxfLayoutLint.lint(dxf(raw))
        assertEquals(1, issues.size)
        assertEquals(DxfLayoutLint.Kind.NOT_ASCII, issues[0].kind)
        assertTrue(issues[0].message.contains("U+00D8 at 5"))
    }
}
