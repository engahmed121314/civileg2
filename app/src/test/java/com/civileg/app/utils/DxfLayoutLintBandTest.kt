package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The crossing test's edge band is measured in the text's height, not in the width of its box.
 *
 * A band exists so that a line along a box's edge, or one that clips its margin, is not reported as drawn through
 * the glyphs. Read as a share of the box width it stops being a margin on a long label: on the flat slab panel's
 * 3689 mm strip labels 12% is 443 mm at each end, about two and a half glyphs, and the A-A strip label's leader -
 * which crosses that label 207 mm deep - was never measured. On the 55-sheet artifact corpus the height band takes
 * the lint from 107 crossings to 116.
 *
 * The cases below are the two directions of that: a leader through the end of a long label is a crossing, and a
 * leader that only clips the last few millimetres of it is still a skim.
 */
class DxfLayoutLintBandTest {

    /** 35 glyphs at height 170: 3689 mm wide, the flat slab strip label's own shape and width. */
    private val longLabel = "BOT: 22 T10-135 (COLUMN STRIP 3000)"

    private fun sheet(labelX: Double, label: String, bubbleX: Double, bubbleY: Double,
                      x2: Double, y2: Double): String {
        val e = StringBuilder()
        e.append(poly("SHEET", listOf(0.0 to 0.0, 9000.0 to 0.0, 9000.0 to 3000.0, 0.0 to 3000.0)))
        e.append(poly("TITLE", listOf(0.0 to 0.0, 1500.0 to 0.0, 1500.0 to 400.0, 0.0 to 400.0)))
        e.append(line("TITLE", 0.0, 200.0, 1500.0, 200.0))
        e.append(text("TEXT", label, labelX, 1000.0, 170.0))
        e.append(circle("TEXT", bubbleX, bubbleY, 51.0))
        e.append(line("TEXT", bubbleX, bubbleY, x2, y2))
        return "0\nSECTION\n2\nENTITIES\n" + e + "0\nENDSEC\n0\nEOF\n"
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
    fun aLeaderThroughTheEndOfALongLabelIsACrossing() {
        // The label spans x 1000..4689. The leader enters it at x 4329, inside the last 443 mm that a band
        // measured as a share of the width blanks, and crosses it about 133 mm deep - the A-A strip label's shape.
        val dxf = sheet(1000.0, longLabel, 4300.0, 1250.0, 4400.0, 900.0)
        assertEquals("a leader 133 mm through a 3584 mm label is drawn through it", 1, crossings(dxf))
    }

    @Test
    fun aLeaderClippingTheLastFewMillimetresIsStillASkim() {
        // The same leader moved to the label's final 6 mm: the box runs to x 4689, the band starts at 4668.6, so
        // a line at 4683 is inside the box and inside the band - a clip of the edge, not through the glyphs.
        val dxf = sheet(1000.0, longLabel, 4683.0, 1250.0, 4683.0, 900.0)
        assertEquals("a leader that only clips the box's edge is not a strike-through", 0, crossings(dxf))
    }

    @Test
    fun aLeaderThroughAShortLabelStillCounts() {
        // No regression: on a short label the old band was small too, and the crossing has to keep counting.
        val dxf = sheet(1000.0, "50 mm", 1100.0, 1250.0, 1100.0, 900.0)
        assertEquals("a leader through a short label is a crossing", 1, crossings(dxf))
    }

    @Test
    fun aLineAlongTheTopEdgeStillFramesTheLabel() {
        // The band's other job: a line drawn along the top edge of the box is not through the glyphs.
        val dxf = sheet(1000.0, longLabel, 4300.0, 1172.0, 4400.0, 1172.0)
        assertEquals("a line 2 mm above the box's top edge frames it", 0, crossings(dxf))
    }
}
