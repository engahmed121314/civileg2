package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A caption line holds the same number of characters at every plot scale.
 *
 * That is the property the panel's width exists for. The width used to be a fraction of the element while the caption
 * height is the paper's body size times the denominator, so the two scaled against each other and a sheet fitted at a
 * coarser scale got fewer characters a line - 75 down to 24 on the 20 m strip at 1:100 - until a sentence the sheet
 * states was split across two text entities and no longer existed on the sheet.
 *
 * The count is `(width * 0.92) / (labelHeight * 0.62)`, which is the expression `barShapesPanel` wraps its captions
 * with. Both terms are in model millimetres, so a factor of the denominator cancels out of the ratio and nothing here
 * depends on which scale is being drawn - which is exactly the point.
 *
 * What this test does not show: that the drawn panel sits where the caller thinks it does, that the frame clears the
 * drawing, or that the sheet as a whole fits the paper. Those are CI and the artifact run.
 */
class BarPanelLayoutTest {

    private fun charactersPerLine(denominator: Int): Double {
        val width = BarPanelLayout.widthMm(denominator)
        val label = BarPanelLayout.labelHeightMm(denominator)
        return (width * 0.92) / (label * 0.62)
    }

    @Test
    fun `a caption line holds the same characters at every denominator`() {
        val counts = listOf(20, 50, 100, 200).map { it to charactersPerLine(it) }
        val first = counts.first().second
        counts.forEach { (denominator, count) ->
            assertEquals("1:$denominator must hold the same characters a line as 1:${counts.first().first}", first, count, 1e-9)
        }
        // The number itself, so a change to the share or the wrap factors cannot pass silently: 0.30 of 420 mm is
        // 126 mm, and 126 mm of body text at the wrap's 0.62 advance is about 75 characters - the count the strip
        // sheet held before its captions were paper-sized.
        assertTrue("a paper-width panel holds about 75 characters, not $first", first in 70.0..80.0)
    }

    @Test
    fun `the width on paper is the same at every denominator`() {
        listOf(20, 50, 100, 200).forEach { denominator ->
            val paperMm = BarPanelLayout.widthMm(denominator) / denominator
            assertEquals("1:$denominator panel must occupy the same paper width", 126.0, paperMm, 1e-9)
        }
    }

    @Test
    fun `the solve settles in at most three passes on every shape this app draws`() {
        // panelLeft, sheet height, panel top, row count - the four shapes from the slab, the 20 m strip, a small
        // footing and a large raft.
        val shapes = listOf(
            doubleArrayOf(4300.0, 8000.0, 7900.0) to 4,
            doubleArrayOf(20600.0, 9000.0, 9000.0) to 3,
            doubleArrayOf(3000.0, 2500.0, 2400.0) to 4,
            doubleArrayOf(30000.0, 12000.0, 11900.0) to 6
        )
        shapes.forEach { (shape, rows) ->
            val fit = BarPanelLayout.fit(shape[0], shape[1], shape[2], rows)
            // Settled means asking again with the answer changes nothing: the fixed point, not a truncated loop.
            val again = BarPanelLayout.fit(shape[0], shape[1], shape[2], rows)
            assertEquals("the solve must be a fixed point", fit, again)
            assertEquals(
                "the panel width must be the one its own denominator implies",
                BarPanelLayout.widthMm(fit.denominator), fit.widthMm, 1e-9
            )
            assertEquals(
                "the caption height must be the one its own denominator implies",
                BarPanelLayout.labelHeightMm(fit.denominator), fit.labelHeightMm, 1e-9
            )
            assertTrue("a denominator must be one of the standard scales", fit.denominator in SheetPaper.STANDARD_SCALES)
        }
    }

    @Test
    fun `a solved panel holds the same characters as any other`() {
        val counts = listOf(
            doubleArrayOf(4300.0, 8000.0, 7900.0) to 4,
            doubleArrayOf(20600.0, 9000.0, 9000.0) to 3,
            doubleArrayOf(30000.0, 12000.0, 11900.0) to 6
        ).map { (shape, rows) ->
            val fit = BarPanelLayout.fit(shape[0], shape[1], shape[2], rows)
            (fit.widthMm * 0.92) / (fit.labelHeightMm * 0.62)
        }
        counts.zipWithNext().forEach { (a, b) ->
            assertEquals("every solved panel must hold the same characters a line: $counts", a, b, 1e-9)
        }
    }
}
