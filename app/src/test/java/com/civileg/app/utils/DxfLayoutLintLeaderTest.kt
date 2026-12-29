package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A callout leader is examined wherever its first point sits on the bubble.
 *
 * DxfExporter.addLeaderCallout draws the leader from the bubble's centre: addLine2D(startX, startY, elbowX, elbowY)
 * with the circle also at startX, startY. leaderCircle() accepted a segment as a leader only when an endpoint lay on
 * the circle's circumference, so on a sheet drawn that way every callout was skipped before the crossing test - not
 * checked and found clean, never examined. On the artifact corpus the flat slab sheet 03-drawing-961dceca has 20
 * circles on the TEXT layer and 20 segments starting at a circle centre; the lint recognised 2 of them and reported
 * 0 crossings on a sheet whose leader runs through a label.
 *
 * These cases are written as DXF text rather than through DxfExporter, so they run without the drawing code: the
 * lint's own parse() is the subject, and a case that needed the exporter to build its input could not say whether a
 * failure was the rule or the builder.
 */
class DxfLayoutLintLeaderTest {

    /** One TEXT label, one bubble circle, one leader - with the leader's first point where [from] says. */
    private fun sheet(from: String): String {
        val entities = StringBuilder()
        // The frame every sheet is drawn with, so the run reports no MISSING_STRUCTURE and the assertions below are
        // about the crossing rule alone.
        entities.append(poly("SHEET", listOf(0.0 to 0.0, 4000.0 to 0.0, 4000.0 to 3000.0, 0.0 to 3000.0)))
        entities.append(poly("TITLE", listOf(0.0 to 0.0, 1500.0 to 0.0, 1500.0 to 400.0, 0.0 to 400.0)))
        entities.append(line("TITLE", 0.0, 200.0, 1500.0, 200.0))
        entities.append(text("TEXT", "BOT: 30 T10-100", 1600.0, 1500.0, 170.0))
        entities.append(circle("TEXT", 2000.0, 1900.0, 51.0))
        // The leader runs from the bubble down through the label, which is the shape the flat slab sheet draws:
        // one leg, from the bubble to the elbow, passing over a bar label.
        val (sx, sy) = when (from) {
            "centre" -> 2000.0 to 1900.0        // what addLeaderCallout draws
            "circumference" -> 2000.0 to 1951.0 // the shape the rule already accepted
            else -> 1000.0 to 1900.0            // no bubble behind it: not a leader at all
        }
        entities.append(line("TEXT", sx, sy, if (from == "elsewhere") 1000.0 else 2000.0, 1400.0))
        return "0\nSECTION\n2\nENTITIES\n" + entities + "0\nENDSEC\n0\nEOF\n"
    }

    private fun line(layer: String, x1: Double, y1: Double, x2: Double, y2: Double) =
        "0\nLINE\n8\n$layer\n10\n$x1\n20\n$y1\n11\n$x2\n21\n$y2\n"

    private fun circle(layer: String, cx: Double, cy: Double, r: Double) =
        "0\nCIRCLE\n8\n$layer\n10\n$cx\n20\n$cy\n40\n$r\n"

    private fun text(layer: String, value: String, x: Double, y: Double, h: Double) =
        "0\nTEXT\n8\n$layer\n10\n$x\n20\n$y\n40\n$h\n1\n$value\n"

    private fun poly(layer: String, pts: List<Pair<Double, Double>>) = buildString {
        append("0\nLWPOLYLINE\n8\n").append(layer).append("\n70\n1\n90\n").append(pts.size).append("\n")
        pts.forEach { append("10\n").append(it.first).append("\n20\n").append(it.second).append("\n") }
    }

    private fun crossings(dxf: String): Int =
        DxfLayoutLint.lint(dxf).count { it.kind == DxfLayoutLint.Kind.LINE_CROSSES_TEXT }

    @Test
    fun aLeaderDrawnFromTheBubbleCentreIsExamined() {
        assertEquals("a leader drawn from the bubble's centre through a label is a crossing", 1, crossings(sheet("centre")))
    }

    @Test
    fun aLeaderDrawnFromTheCircumferenceIsStillExamined() {
        assertEquals("the shape the rule already read must keep working", 1, crossings(sheet("circumference")))
    }

    @Test
    fun aSegmentWithNoBubbleBehindItIsNotALeader() {
        assertEquals("a segment that touches no circle is not a callout leader", 0, crossings(sheet("elsewhere")))
    }

    @Test
    fun theSheetWithoutTheCrossingStillReportsNothingElse() {
        // The control for the three above: with the leader moved out of the label, the same sheet is clean, so a
        // case cannot pass by the lint reporting a crossing for some other reason.
        val dxf = sheet("centre").replace("10\n1600.0\n20\n1500.0", "10\n2600.0\n20\n1500.0")
        assertTrue("the control sheet should report no crossing", crossings(dxf) == 0)
    }
}
