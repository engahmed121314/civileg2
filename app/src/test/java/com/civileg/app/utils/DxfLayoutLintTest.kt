package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Runs [DxfLayoutLint] over every sheet in [DxfLintCases]. A failing run prints, per sheet, the two
 * overlapping texts, the text that leaves the border or sits in the title block, or the line that
 * crosses a text, each with layer and coordinates.
 */
class DxfLayoutLintTest {

    @Test
    fun everySampleSheetPassesTheLayoutLint() {
        // The subject of this test is a list of sheets, so say the list is not empty before reading the total: an
        // empty list lints nothing and the run below passes on it.
        assertTrue("no sample sheets in DxfLintCases: the lint would examine nothing", DxfLintCases.all.isNotEmpty())
        val report = StringBuilder()
        var total = 0
        var framed = 0
        for (case in DxfLintCases.all) {
            val exporter = DxfExporter()
            val dxf = exporter.renderToString(case.build())
            val parsed = DxfLayoutLint.parse(dxf)
            // Every check in the lint is a loop over a collection filtered out of the drawing, and a loop over
            // nothing records nothing: a sheet that stops emitting its frame comes back clean, exactly as a sheet
            // that was examined and found correct does. The frame the app draws every sheet with
            // (DxfExporter.addSheetFrame) writes one closed SHEET border, one closed four-point TITLE block and
            // three TITLE lines, so a sheet whose TITLE block stopped being emitted is a sheet whose TITLE_BLOCK
            // loop never ran. Assert the frame here, per sheet, where the case name can say which sheet lost it.
            assertTrue("${case.name}: the drawing carries no text entity at all", parsed.texts.isNotEmpty())
            if (parsed.polys.any { it.layer.equals("SHEET", true) && it.closed }) {
                framed++
                assertTrue(
                    "${case.name}: a closed SHEET border with no closed four-point TITLE block, " +
                        "so the title-block checks examined nothing",
                    parsed.polys.any { it.layer.equals("TITLE", true) && it.closed && it.pts.size == 4 }
                )
                assertTrue(
                    "${case.name}: a closed SHEET border with no TITLE-layer line, " +
                        "so the title-block divider check examined nothing",
                    parsed.lines.any { it.layer.equals("TITLE", true) }
                )
            }
            val issues = DxfLayoutLint.lint(parsed)
            total += issues.size
            report.append(DxfLayoutLint.report(case.name, issues))
            // The extent notes() fitted the paper to, printed only where something still fails: the next change to the
            // fit is then arithmetic against a number instead of a reading of the code.
            if (issues.isNotEmpty()) {
                // The report can name a coordinate, but a person who has to move the label needs the drawing. The
                // sheets are built in memory here and written nowhere, so the drawing the lint found was gone when
                // the run ended: one investigation could not be finished and two artifact dispatches were spent
                // rebuilding a sheet this loop already held. The upload step takes build/reports/tests/, which is
                // where the two sheet tests already put their DXFs, so a failing sheet lands in the same artifact.
                val written = sheetFileFor(case.name)
                written.parentFile.mkdirs()
                written.writeText(dxf)
                report.append("    sheet: ").append(written.path).append('\n')
                val fitted = exporter.lastSheetExtent
                report.append("    fitted: left=")
                    .append(fitted?.get(0)?.toString() ?: "not set by notes()")
                    .append(" right=").append(fitted?.get(1)?.toString() ?: "-")
                    .append(" top=").append(fitted?.get(2)?.toString() ?: "-")
                    .append(" extentHeightMm=").append(fitted?.get(3)?.toString() ?: "-")
                    .append('\n')
            }
        }
        assertTrue(
            "no sheet in the sample set carried a closed SHEET border: the border and title-block checks examined nothing",
            framed > 0
        )
        assertTrue("DXF layout lint found $total issue(s) in ${DxfLintCases.all.size} sheets:\n$report", total == 0)
    }

    /**
     * The file a failing sheet is written to, named after the sheet the way the lint names it, so the artifact and
     * the test message carry one name for one drawing.
     */
    internal fun sheetFileFor(caseName: String): File {
        val slug = caseName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        return File("build/reports/tests/dxf", "lint-$slug.dxf.txt")
    }

    @Test
    fun aFailingSheetIsNamedSoItsDrawingCanBeFound() {
        // The two sheets the lint reds on today, and the shape of every name after them: the artifact file, the
        // test message and the lint line all carry the sheet's own words, slugged, and nothing else.
        assertEquals(
            File("build/reports/tests/dxf/lint-slab-sheet-scheduled-ecp-laps-and-cranks.dxf.txt"),
            sheetFileFor("slab sheet scheduled ECP laps and cranks")
        )
        assertEquals(
            File("build/reports/tests/dxf/lint-strap-footing-5-0-m.dxf.txt"),
            sheetFileFor("strap footing 5.0 m")
        )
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
        // The sheet carries the frame addSheetFrame draws - the border, the closed TITLE block and its dividers -
        // so the border check has a border to measure against; the block sits clear of the text under test.
        val sheet = rect(0.0, 0.0, 1000.0, 800.0, "SHEET")
        val block = rect(0.0, 600.0, 400.0, 800.0, "TITLE")
        val rowLine = line(0.0, 700.0, 400.0, 700.0, "TITLE")
        val cellLine = line(200.0, 600.0, 200.0, 700.0, "TITLE")
        val cellLineUpper = line(200.0, 700.0, 200.0, 800.0, "TITLE")
        val issues = DxfLayoutLint.lint(
            dxf(sheet, block, rowLine, cellLine, cellLineUpper, text(950.0, 100.0, "OVER THE EDGE", 40.0))
        )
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
        val border = rect(-100.0, -100.0, 1100.0, 300.0, "SHEET")
        val sheet = dxf(border, block, divider, subtitle)
        // The lint finds a crossing only through a closed four-point TITLE polygon and a TITLE line. If the parse stops
        // seeing either one the loop has nothing to visit; the fixture holds exactly one of each, so say so first.
        val parsed = DxfLayoutLint.parse(sheet)
        assertEquals("title blocks the lint can see", 1, parsed.polys.count { it.layer.equals("TITLE", true) && it.closed && it.pts.size == 4 })
        assertEquals("title-layer lines the lint can see", 1, parsed.lines.count { it.layer.equals("TITLE", true) })
        val issues = DxfLayoutLint.lint(sheet)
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
}
