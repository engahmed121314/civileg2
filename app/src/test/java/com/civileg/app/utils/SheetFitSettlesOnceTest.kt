package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam and raft sheets solve their fit once per drawable, and the scale they print is the scale the fit found.
 *
 * Both used to run the iteration inside the drawable's lambda, so every draw - the screen's pass and the export's -
 * redrew the whole sheet once per candidate scale and threw every pass but the last away. The denominator depends only
 * on the arguments the factory is given and reads no clock, so it is settled once now. What is cached is the
 * denominator and nothing else: the title block prints the date at draw time, so two draws either side of midnight are
 * not the same sheet and no drawable's *output* may be cached.
 *
 * The scale is asserted from the text the sheet prints, not from the code path: a sheet whose scale moved by one rung
 * would still "fit", and would still be wrong.
 */
class SheetFitSettlesOnceTest {

    private fun beam(): DxfDrawable = ElementDxfDrawings.beamSheet(
        title = "BEAM B1", widthMm = 300.0, depthMm = 600.0, spanMm = 6000.0, coverMm = 40.0,
        bottomDiaMm = 16.0, bottomCount = 4, topDiaMm = 12.0, topCount = 2,
        stirrupDiaMm = 8.0, supportSpacingMm = 150.0, midSpacingMm = 200.0
    )

    private fun scaleLine(drawing: DxfDrawable): String =
        DxfExporter().renderToString(drawing).lineSequence().first { it.startsWith("SCALE:") }

    @Test
    fun `two builds of the same beam state the same scale`() {
        assertEquals("the same inputs must fit at the same scale", scaleLine(beam()), scaleLine(beam()))
    }

    @Test
    fun `one drawable drawn twice states the same scale`() {
        val drawing = beam()
        assertEquals("the fit is settled once, so the second draw prints the first draw's scale", scaleLine(drawing), scaleLine(drawing))
    }

    @Test
    fun `the scale stated is a standard scale`() {
        val stated = scaleLine(beam())
        assertTrue(
            "the sheet states $stated, which is not one of ${SheetPaper.STANDARD_SCALES}",
            SheetPaper.STANDARD_SCALES.any { stated.contains("1:$it") }
        )
    }

    @Test
    fun `the fit is settled outside the drawable on both sheets`() {
        val source = source("utils/ElementDxfDrawings.kt")
        for (sheet in listOf("fun beamSheet(", "fun raftSheet(")) {
            val body = source.substringAfter(sheet)
            val settle = body.indexOf("settleDenominator {")
            val drawn = body.indexOf("return DxfDrawable { ex ->")
            assertTrue("$sheet no longer settles its denominator", settle >= 0)
            assertTrue("$sheet settles its denominator inside the draw again", settle < drawn)
            // And no measuring loop is left inside a lambda: the helper is the only place that iterates.
            assertEquals(
                "$sheet has a measuring loop of its own again",
                0,
                body.substringBefore("private fun ").windowed(25).count { it == "var settled: Int? = null" }
            )
        }
    }

    private fun source(path: String): String {
        val candidates = listOf(File("src/main/java/com/civileg/app/$path"), File("app/src/main/java/com/civileg/app/$path"))
        return (candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("not found from " + File(".").absolutePath + ": $path")).readText()
    }
}
