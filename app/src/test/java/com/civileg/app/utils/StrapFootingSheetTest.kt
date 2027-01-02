package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The strap footing sheet carries both pads, the strap, the calc's cover and a PRELIMINARY schedule, with no placeholder text. The total row reads TOTAL and carries no status word: what is preliminary about the
 * weights is stated in the sheet's note, where a reader meets the reason. */
class StrapFootingSheetTest {
    @Test
    fun strapFootingSheet_drawsPadsStrapAndSchedule() {
        val d = ElementDxfDrawings.strapFootingSheet(
            "STRAP FOOTING", 5000.0, 300.0, 600.0, 300.0, 300.0,
            ElementDxfDrawings.StrapPad(1500.0, 1200.0, 500.0, 8, 16.0, 160.0),
            ElementDxfDrawings.StrapPad(1800.0, 1800.0, 550.0, 10, 16.0, 180.0),
            400.0, 700.0, 60.0, 4, 20.0, 3, 20.0, 8.0, 150.0,
            fyMpa = 400.0, fcuMpa = 30.0, code = "SBC"
        )
        val s = DxfExporter().renderToString(d)
        listOf("1500", "1800", "5000", "700", "TOTAL", "COVER 60 mm", "CODE COVER NOT VERIFIED", "PROPERTY LINE")
            .forEach { assertTrue(it, s.contains(it)) }
        // The total row states a quantity, not a status: the word that used to follow it was a verdict on a heading,
        // and the reason the weights are preliminary is stated in the sheet's own note, not on the row.
        assertFalse("the total row carries no status word", s.contains("TOTAL (PRELIMINARY)"))
        assertTrue(!s.contains("NOT ASSESSED"))
    }

    @Test
    fun aRefusedTopRowIsNotDrawnAndTheSheetSaysSo() {
        fun sheet(topBars: Int, note: String?) = ElementDxfDrawings.strapFootingSheet(
            "STRAP FOOTING", 5000.0, 300.0, 600.0, 300.0, 300.0,
            ElementDxfDrawings.StrapPad(1500.0, 1200.0, 500.0, 8, 16.0, 160.0),
            ElementDxfDrawings.StrapPad(1800.0, 1800.0, 550.0, 10, 16.0, 180.0),
            400.0, 700.0, 60.0, topBars, 20.0, 3, 20.0, 8.0, 150.0,
            topRefusalNote = note,
            fyMpa = 400.0, fcuMpa = 30.0, code = "SBC"
        )
        val drawn = DxfExporter().renderToString(sheet(4, null))
        // A single token so the notes block's word wrap cannot split it across two text entities.
        val refused = DxfExporter().renderToString(sheet(0, "REFUSAL-TOKEN"))
        // The top bar line is an entity on layer REBAR_TOP; the layer table is identical in both files, so the
        // difference in occurrences is the line itself.
        assertTrue(
            "a refused top row must not be drawn as a bar",
            drawn.lines().count { it.contains("REBAR_TOP") } > refused.lines().count { it.contains("REBAR_TOP") }
        )
        assertTrue(refused.contains("TOP MAT NOT PLACED"))
        assertTrue("the refusal sentence reaches the sheet", refused.contains("REFUSAL-TOKEN"))
        assertFalse(drawn.contains("TOP MAT NOT PLACED"))
    }
}
