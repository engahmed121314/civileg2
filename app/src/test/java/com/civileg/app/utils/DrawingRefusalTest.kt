package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A page that cannot draw its own drawing says so on the sheet, by name.
 *
 * It used to fall back to a screenshot of the phone: a picture of the app where the drawing should be, which prints,
 * looks like a drawing, and says nothing about the page having failed. The refusal is the opposite - visible,
 * specific and listable, so ten pages that refuse print ten names and each one is a work item.
 */
class DrawingRefusalTest {

    @Test
    fun theRefusalNamesThePageAndGivesOneReason() {
        val line = DrawingRefusal.line("Shear Wall", "the page produced no drawing data")
        assertEquals(
            "DRAWING NOT RENDERED - Shear Wall: the page's drawing could not be rendered (the page produced no drawing data).",
            line
        )
        assertEquals("one sentence, one full stop", 1, line.count { it == '.' && !it.isDigit() })
    }

    @Test
    fun tenPagesProduceTenDifferentLines() {
        val pages = listOf("Shear Wall", "Seismic", "Combined Footing", "Footing", "Slab", "Flat Slab", "Tank", "Stair", "Pile", "Beam")
        val lines = pages.map { DrawingRefusal.line(it, "the drawing data held no entities") }
        assertEquals("one line per page", pages.size, lines.distinct().size)
        for ((page, line) in pages.zip(lines)) {
            assertTrue("the line names $page: $line", line.contains(page))
        }
    }

    @Test
    fun theReasonTheRendererGivesIsWhatTheSheetPrints() {
        // The renderer's own reasons: no drawing data, no entities, no extent, or the exception. The refusal carries
        // the reason through rather than replacing it with a generic sentence.
        for (reason in listOf(
            "the page produced no drawing data",
            "the drawing data held no entities",
            "the drawing data has no extent to draw"
        )) {
            val line = DrawingRefusal.line("Footing", reason)
            assertTrue("the reason reaches the sheet: $line", line.contains(reason))
        }
    }
}
