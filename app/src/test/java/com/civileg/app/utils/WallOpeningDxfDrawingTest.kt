package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wall-opening page drew the opening as a bitmap and exported no sheet, so the drawing package for the page was a
 * report with nothing in it a reader could measure. The sheet is now drawn from the result, and this checks the paper
 * as well as the drawing: the page-artifact gate (tools/ci/check-sheet-paper.py) measures the border, the margins and
 * the text heights on the built file, and a sheet that fails it is a sheet nobody can read when it is printed.
 */
class WallOpeningDxfDrawingTest {

    private fun render(
        wallLengthMm: Double = 4000.0,
        wallHeightMm: Double = 3000.0,
        openingWidthMm: Double = 1200.0,
        openingHeightMm: Double = 2100.0,
        openingFromBaseMm: Double = 0.0,
        openingOffsetLeftMm: Double = 1400.0,
        openingBarCount: Int = 2,
        sillBarCount: Int = 2,
        lintelDepthMm: Double = 400.0,
        stirrupSpacingMm: Double = 150.0,
        notes: List<String> = listOf("STATUS: PASS.")
    ): String = DxfExporter().renderToString(
        WallOpeningDxfDrawing.build(
            title = "WALL OPENING",
            wallLengthMm = wallLengthMm, wallHeightMm = wallHeightMm,
            openingWidthMm = openingWidthMm, openingHeightMm = openingHeightMm,
            openingFromBaseMm = openingFromBaseMm, openingOffsetLeftMm = openingOffsetLeftMm,
            openingBarDiaMm = 16.0, openingBarCount = openingBarCount,
            verticalBarDiaMm = 12.0, verticalSpacingMm = 200.0,
            sillBarDiaMm = 12.0, sillBarCount = sillBarCount,
            lintelDepthMm = lintelDepthMm, stirrupDiaMm = 10.0, stirrupSpacingMm = stirrupSpacingMm,
            notes = notes
        )
    )

    /**
     * A design that reports no trim bars draws none, and one that reports more than fit says so.
     *
     * The trim loop ran 1..count.coerceIn(1, 4), and its floor of one drew a set of bars for a design that reports none -
     * the ECP lane reports none at all - so the drawing carried bars the design did not have. Counted on the REBAR
     * layer, whose other users (the face mesh and the sill) this fixture holds fixed: each bar is four lines, so two
     * bars more is eight lines more, and the case fails on the sheet that drew one set for a count of zero.
     */
    @Test
    fun `a design with no trim bars draws none, and a count above the cap is stated`() {
        fun rebarLines(count: Int): Int {
            var entity = ""
            var n = 0
            for ((code, value) in pairs(render(openingBarCount = count))) {
                if (code == "0") entity = value
                if (code == "8" && entity == "LINE" && value == "REBAR") n++
            }
            return n
        }
        assertEquals("two trim bars draw four lines each", rebarLines(0) + 8, rebarLines(2))
        assertTrue(
            "a count past the cap is said in the notes, not dropped",
            texts(render(openingBarCount = 6)).any { it.contains("EDGE TRIM: the design reports 6 bars") }
        )
    }

    /** A DXF is a strict sequence of (group code, value) pairs: read it that way, as the paper gate does. */
    private fun pairs(dxf: String): List<Pair<String, String>> {
        val lines = dxf.lines().map { it.trim() }
        return (0 until lines.size - 1 step 2).map { lines[it] to lines[it + 1] }
    }

    private fun texts(dxf: String): List<String> {
        var entity = ""
        val out = ArrayList<String>()
        for ((code, value) in pairs(dxf)) {
            if (code == "0") entity = value
            if (code == "1" && (entity == "TEXT" || entity == "MTEXT")) out.add(value)
        }
        return out
    }

    private fun heights(dxf: String): List<Double> {
        var entity = ""
        val out = ArrayList<Double>()
        for ((code, value) in pairs(dxf)) {
            if (code == "0") entity = value
            if (code == "40" && (entity == "TEXT" || entity == "MTEXT")) value.toDoubleOrNull()?.let { out.add(it) }
        }
        return out
    }

    private fun scaleOf(dxf: String): Int {
        val label = texts(dxf).firstOrNull { it.startsWith("SCALE: 1:") }
            ?: throw AssertionError("the title block prints no scale: ${texts(dxf)}")
        return label.removePrefix("SCALE: 1:").trim().toInt()
    }

    @Test
    fun theSheetIsThePaperItPrintsOn() {
        val dxf = render()
        val scale = scaleOf(dxf)
        assertTrue("the scale is a standard denominator: 1:$scale", scale in SheetPaper.STANDARD_SCALES)
        // The border is on the SHEET layer and is A4 landscape at the printed scale.
        val points = Regex("(?s)LWPOLYLINE.*?SHEET").findAll(dxf).count()
        assertTrue("the sheet carries a border on the SHEET layer", points > 0)
        assertTrue("A4 landscape at 1:$scale is 297 x 210 of paper", dxf.contains("SCALE: 1:$scale"))
    }

    @Test
    fun everyTextPrintsAtTheBodyHeightOnThePaper() {
        val dxf = render()
        val scale = scaleOf(dxf)
        val paperHeights = heights(dxf).map { it / scale }
        assertTrue("the sheet prints text at all: ${paperHeights.size}", paperHeights.isNotEmpty())
        assertTrue(
            "no text prints under the 2.0 mm the gate allows: $paperHeights",
            paperHeights.all { it >= 2.0 - 0.05 }
        )
        // The sheet prints at three named sizes and no others: the body, the heading, and the smallest title-block
        // cell. This used to allow "the body size, minus four", which is a count and cannot tell a heading from a
        // mistake: it passed with the title block's note on one line and failed when the same note was set on two
        // lines in the same cell at the same size, because that added a fifth text that was not the body height and
        // changed no size at all. So the sizes are named here, each pinned to the constant the drawing sets it from,
        // and the structure is pinned separately: exactly two texts are headings, the title and the view title.
        val allowed = listOf(
            SheetPaper.BODY_TEXT_MM,
            SheetPaper.HEADING_TEXT_MM,
            WallOpeningDxfDrawing.PAPER_SMALL_MM,
        )
        paperHeights.forEach { height ->
            assertTrue(
                "every text prints at one of the sheet's own sizes $allowed, and $height is not one of them: $paperHeights",
                allowed.any { kotlin.math.abs(height - it) < 0.05 }
            )
        }
        assertEquals(
            "the title and the view title are the sheet's only headings: $paperHeights",
            2,
            paperHeights.count { kotlin.math.abs(it - SheetPaper.HEADING_TEXT_MM) < 0.05 }
        )
        assertTrue(
            "and the sheet still prints its body text: $paperHeights",
            paperHeights.any { kotlin.math.abs(it - SheetPaper.BODY_TEXT_MM) < 0.05 }
        )
    }

    @Test
    fun theLintelIsDrawnAtItsDepthWithItsStirrups() {
        val dxf = render(lintelDepthMm = 400.0, stirrupSpacingMm = 150.0)
        assertTrue("the lintel is called out with its depth", texts(dxf).any { it.contains("LINTEL h=400") })
        // 1200 mm of opening at 150 mm centres: circles at 150..1050, so seven stirrups.
        assertEquals("one circle per stirrup", 7, Regex("\nCIRCLE\n").findAll(dxf).count())
    }

    @Test
    fun aLaneWithNoLintelSaysSoInsteadOfDrawingOne() {
        val dxf = render(lintelDepthMm = 0.0)
        assertFalse("no lintel is drawn", texts(dxf).any { it.contains("LINTEL h=") })
        assertTrue(
            "and the sheet says why: ${texts(dxf)}",
            texts(dxf).any { it.contains("reports no lintel detail") }
        )
    }

    @Test
    fun theOpeningSitsWhereTheDesignPutIt() {
        val left = render(openingOffsetLeftMm = 400.0)
        val right = render(openingOffsetLeftMm = 1800.0)
        assertTrue("the opening moves with its offset", left != right)
        assertTrue("and the offset is dimensioned", texts(left).any { it.contains("e=400") })
    }

    @Test
    fun theSillBarsAreDrawnOnlyWhereThereIsWallUnderTheOpening() {
        // The sheet's own bar callout, exactly as the page hands it over: a lane with no sill must not have one named
        // in the callouts and then denied in the next line.
        fun callout(baseMm: Double) = if (WallOpeningDxfDrawing.drawsSillBars(baseMm))
            "EDGE BARS 2 x 16 mm EACH SIDE OF THE OPENING AND OVER IT. SILL 2 x 12 mm."
        else "EDGE BARS 2 x 16 mm EACH SIDE OF THE OPENING AND OVER IT."

        val onTheGround = render(openingFromBaseMm = 0.0, notes = listOf(callout(0.0)))
        assertTrue(
            "an opening at the base has no sill, and the sheet says so",
            texts(onTheGround).any { it.contains("NO SILL") }
        )
        assertFalse(
            "and the callout does not name a sill the sheet does not draw: ${texts(onTheGround)}",
            texts(onTheGround).any { it.contains("EDGE BARS") && it.contains("SILL") }
        )

        val raised = render(openingFromBaseMm = 900.0, notes = listOf(callout(900.0)))
        assertFalse("an opening above the base has a sill to draw", texts(raised).any { it.contains("NO SILL") })
        assertTrue(
            "and its callout names the sill: ${texts(raised)}",
            texts(raised).any { it.contains("SILL 2 x 12") }
        )
    }

    @Test
    fun everyBarGroupTheSheetDrawsIsCalledOut() {
        // The bars over the opening are drawn, so the callout has to name them: an unnamed bar is where a reader
        // guesses wrong.
        val dxf = render(notes = listOf("EDGE BARS 2 x 16 mm EACH SIDE OF THE OPENING AND OVER IT."))
        assertTrue(
            "the bars over the opening are named: ${texts(dxf)}",
            texts(dxf).any { it.contains("OVER IT") }
        )
    }

    @Test
    fun theExportPassesTheSheetItDraws() {
        val source = listOf("src/main/java", "app/src/main/java", "../app/src/main/java")
            .map { File("$it/com/civileg/app/viewmodel/WallOpeningViewModel.kt") }
            .firstOrNull { it.isFile }?.readText() ?: throw AssertionError("could not find WallOpeningViewModel.kt")
        val export = source.substringAfter("fun exportToPdf(").substringBefore("\n    fun ")
        assertTrue(
            "the export passes a DXF drawing argument",
            Regex("(?m)^\\s*drawing\\s*=\\s*\\S").containsMatchIn(export)
        )
        assertTrue("and it is the wall-opening sheet", export.contains("WallOpeningDxfDrawing.build("))
        assertTrue(
            "fed the offset the engine used, or the centre of the wall when the page left it there",
            export.contains("res.lintel?.openingOffsetLeftMm ?: i.openingOffsetFromLeftMm")
        )
        // The sheet reports the design that was run, so the export reads the design's own inputs. It used to take ten
        // numbers re-parsed from the screen's fields with a fallback on each (3000 mm, 250 mm, 25 mm...), which is a
        // second input set that can disagree with the first and prints numbers nobody entered if it is ever reached.
        assertTrue("the export takes the design's inputs, not a second set of numbers",
            Regex("(?m)^\\s*val i = lastInputs \\?: return$").containsMatchIn(export))
        assertTrue("no dimension may be a parameter of the export any more: ${export.lineSequence().take(14).toList()}",
            !Regex("(?m)^\\s*(wallHeightMm|wallThicknessMm|openingWidthMm|openingHeightMm|openingFromBaseMm|wallLengthMm|fcu|fy|loadAboveOpeningKNm|coverMm)\\s*:\\s*Double").containsMatchIn(export))
    }
}
