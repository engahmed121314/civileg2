package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cap that keeps a dimension string inside the spacing it has to live in has to run on a real sheet.
 *
 * Two parallel dimension lines close together cannot carry text taller than the gap between them, so the flush takes
 * the tightest spacing on the sheet and caps the style by half of it, with the paper floor raising it back if the cap
 * would go below it. The tightest spacing used to be read from every pair of dimension lines in a group, including
 * pairs on the same line: a chain of five segments gives five entries at one base, the gap between a line and itself
 * is zero, and the cap was skipped for the whole sheet whenever that zero won. Every sheet draws a chain, so the cap
 * never ran.
 *
 * These tests read the emitted text height, so they fail on the behaviour rather than on the shape of the code: with
 * one dimension line sharing another's base, the size must be the same as without it.
 */
class DxfDimensionSpacingCapTest {

    /** Every TEXT height the flush wrote, in file order. */
    private fun heights(withCoincidentLine: Boolean, denominator: Int? = 200): List<Double> {
        val dxf = DxfExporter().renderToString(DxfDrawable { ex ->
            // A chain of two segments on one line, then a dimension line 274 mm away: two strings that cannot both be
            // taller than the gap, which is the case a raft sheet carries.
            ex.addDimensionH(0.0, 1000.0, 6401.97, "1000", offset = 100.0)
            ex.addDimensionH(1000.0, 2000.0, if (withCoincidentLine) 6401.97 else 9401.97, "1000", offset = 100.0)
            ex.addDimensionH(0.0, 6000.0, 6127.5, "6000", offset = 100.0)
            // A text height far above the floor, so the cap is what decides the size and not the floor.
            ex.flushDimensionText(1700.0, denominator)
        })
        val lines = dxf.split("\n")
        val out = ArrayList<Double>()
        var inBlock = false
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val value = lines[i + 1].trim()
            if (code == "0" && value == "BLOCK") inBlock = true
            if (code == "0" && value == "ENDBLK") inBlock = false
            if (inBlock && code == "40") value.toDoubleOrNull()?.let { out.add(it) }
            i += 2
        }
        return out
    }

    @Test
    fun oneDimensionLineOnAnothersBaseDoesNotChangeTheTextSize() {
        assertEquals(
            "a second dimension sharing a line is not a spacing: it must not change the size of any string",
            heights(withCoincidentLine = false),
            heights(withCoincidentLine = true)
        )
    }

    /**
     * The cap is a paper rule, so it applies where there is a paper. A drawing flushed with no denominator - plan2d,
     * waffle, seismic and soil structure all do - keeps the height it asked for rather than being sized by a rule about
     * a sheet it does not have, and it is also the case where no floor protects it from being pulled smaller.
     */
    @Test
    fun aDrawingWithNoPaperIsNotCapped() {
        assertEquals(
            "a drawing with no denominator must keep its own text height",
            listOf(1700.0, 1700.0, 1700.0),
            heights(withCoincidentLine = true, denominator = null)
        )
    }

    @Test
    fun theCapHoldsTheStringsAtThePaperFloorNotAtTheUncappedHeight() {
        val hs = heights(withCoincidentLine = true)
        assertTrue("the flush wrote no text heights: $hs", hs.isNotEmpty())
        // 2.0 mm floor at 1:200 is 400 units; the uncapped height would be 1700.
        hs.forEach { h ->
            assertEquals("a dimension string at $h mm is not the 2.0 mm floor at 1:200", 400.0, h, 0.01)
        }
    }
}
