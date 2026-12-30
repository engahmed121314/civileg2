package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A notes column puts the band beside the drawing, and leaves every other sheet alone.
 *
 * The flag is off by default, so a sheet that does not pass it composes exactly as it did. What is pinned here is the
 * geometry contract of the mode itself: the band's lines start to the right of the drawing, the title block sits at
 * the column's bottom rather than under the drawing, and the scale the sheet states is one the paper offers.
 */
class SheetNotesColumnTest {

    private val note = "A NOTE LINE LONG ENOUGH TO WRAP IN THE COLUMN, AND IT HAS TO PRINT WHOLE"

    private fun dxf(column: Double): String = DxfExporter().renderToString(
        DxfDrawable { ex ->
            ex.addLine2D(0.0, 0.0, 120.0, 0.0, "COLUMNS")
            ex.addLine2D(120.0, 0.0, 120.0, 80.0, "COLUMNS")
            ex.addLine2D(120.0, 80.0, 0.0, 80.0, "COLUMNS")
            ex.sheet(
                title = "TWO COLUMNS",
                widthMm = 120.0,
                heightMm = 80.0,
                line1 = "TEST",
                line2 = "",
                summaryLines = List(8) { note },
                notesColumnMm = column
            )
        }
    )

    private data class Text(val s: String, val h: Double, val x: Double, val y: Double)

    private fun texts(dxf: String): List<Text> {
        val out = ArrayList<Text>()
        val lines = dxf.replace("\r\n", "\n").split('\n')
        var entity = ""
        var h = 0.0; var x = 0.0; var y = 0.0; var s = ""
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim(); val v = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> {
                    if ((entity == "TEXT" || entity == "MTEXT") && h > 0.0) out.add(Text(s, h, x, y))
                    entity = v; h = 0.0; x = 0.0; y = 0.0; s = ""
                }
                "40" -> h = v.toDoubleOrNull() ?: 0.0
                "10" -> x = v.toDoubleOrNull() ?: 0.0
                "20" -> y = v.toDoubleOrNull() ?: 0.0
                "1" -> s = v
            }
        }
        return out
    }

    private fun scale(dxf: String): Int =
        texts(dxf).map { it.s }.firstOrNull { it.startsWith("SCALE: 1:") }
            ?.removePrefix("SCALE: 1:")?.trim()?.toIntOrNull() ?: 0

    @Test
    fun `the band is drawn to the right of the drawing`() {
        val d = dxf(140.0)
        val s = scale(d)
        assertTrue("the sheet states its scale", s > 0)
        val notes = texts(d).filter { it.s == note || it.s.startsWith("A NOTE LINE") }
        assertTrue("the notes reach the sheet", notes.isNotEmpty())
        val drawingRight = 120.0 * s
        for (n in notes) {
            assertTrue("a note line starts at x=${n.x}, inside the drawing which ends at $drawingRight", n.x > drawingRight)
        }
    }

    @Test
    fun `the title block sits at the column's bottom`() {
        val d = dxf(140.0)
        val s = scale(d)
        val block = texts(d).first { it.s.startsWith("SCALE: 1:") }
        assertTrue("the block is right of the drawing", block.x > 120.0 * s)
        assertTrue("the block is not under the drawing's floor", block.y >= 0.0)
    }

    @Test
    fun `the stated scale is a rung`() {
        val s = scale(dxf(140.0))
        assertTrue("1:$s is one of the standard scales", SheetPaper.STANDARD_SCALES.contains(s))
    }

    @Test
    fun `without the flag the notes are under the drawing`() {
        val d = dxf(0.0)
        val s = scale(d)
        assertTrue("the sheet states its scale", s > 0)
        val notes = texts(d).filter { it.s.startsWith("A NOTE LINE") }
        assertTrue("the notes reach the sheet", notes.isNotEmpty())
        val drawingLeft = 0.0
        for (n in notes) {
            assertTrue("a stacked note line starts at the paper's margin, x=${n.x}", n.x >= drawingLeft)
        }
        // The band hangs below the drawing: every note line is lower than the drawing's floor.
        for (n in notes) {
            assertTrue("a stacked note line sits under the drawing, y=${n.y}", n.y < 0.0)
        }
    }
}
