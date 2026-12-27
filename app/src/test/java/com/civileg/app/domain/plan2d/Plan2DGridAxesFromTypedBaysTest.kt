// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Two different grids typed into the page's two fields give two different sets of axes, dimensions and overall sizes.
 *
 * This is the case that tells a page drawing his numbers from a page drawing a constant: the same model, the same
 * drawing description the page and the exported sheet share, fed only by what he typed. Nothing here sets a span by
 * hand, so a constant that survived anywhere in the grid path would show up as two identical drawings.
 */
class Plan2DGridAxesFromTypedBaysTest {

    /** The drawing the page would show for the two fields as typed, read exactly the way the page reads them. */
    private fun drawingOf(xField: String, yField: String): PlanDrawing.Drawing {
        val x = (Plan2DGridInput.read(xField) as Plan2DGridInput.Read.Ok).spansMm
        val y = (Plan2DGridInput.read(yField) as Plan2DGridInput.Read.Ok).spansMm
        return PlanDrawing.of(PlanState(grid = GridSpec(x, y)), emptyMap(), emptyMap())
    }

    @Test
    fun `one typed grid gives its own axes, bays and overall size`() {
        val drawing = drawingOf("5000,5000,5000", "4000,4000")

        assertEquals(listOf("A", "B", "C", "D"), drawing.xLabels)
        assertEquals(listOf("1", "2", "3"), drawing.yLabels)
        assertEquals(listOf("5.00", "5.00", "5.00"), drawing.xSpans.map { it.text })
        assertEquals(listOf("4.00", "4.00"), drawing.ySpans.map { it.text })
        assertEquals(15000.0, drawing.xOverallMm, 1e-9)
        assertEquals(8000.0, drawing.yOverallMm, 1e-9)
    }

    @Test
    fun `a second typed grid gives a different axis set, not the first one again`() {
        val first = drawingOf("5000,5000,5000", "4000,4000")
        val second = drawingOf("6200,4800", "3500,3500,4100")

        assertEquals(listOf("A", "B", "C"), second.xLabels)
        assertEquals(listOf("1", "2", "3", "4"), second.yLabels)
        assertEquals(listOf("6.20", "4.80"), second.xSpans.map { it.text })
        assertEquals(listOf("3.50", "3.50", "4.10"), second.ySpans.map { it.text })
        assertEquals(11000.0, second.xOverallMm, 1e-9)
        assertEquals(11100.0, second.yOverallMm, 1e-9)

        assertNotEquals(first.xLabels, second.xLabels)
        assertNotEquals(first.yLabels, second.yLabels)
        assertNotEquals(first.xSpans.map { it.text }, second.xSpans.map { it.text })
        assertNotEquals(first.xOverallMm, second.xOverallMm, 1e-9)
    }

    @Test
    fun `unequal bays are dimensioned one by one, as typed`() {
        val drawing = drawingOf("6000,4500,7500", "4000")

        assertEquals(listOf("6.00", "4.50", "7.50"), drawing.xSpans.map { it.text })
        assertEquals(18000.0, drawing.xOverallMm, 1e-9)
        // The line positions are the running sum of his bays, so an unequal grid puts its nodes where his numbers do.
        assertEquals(listOf(0.0, 6000.0, 10500.0, 18000.0), drawing.xLinesMm)
    }

    @Test
    fun `a grid typed in Arabic digits draws the same axes as the same grid in Latin digits`() {
        val latin = drawingOf("5000,5000", "4000")
        val arabic = drawingOf("\u0665\u0660\u0660\u0660\u060C\u0665\u0660\u0660\u0660", "\u0664\u0660\u0660\u0660")

        assertEquals(latin.xLabels, arabic.xLabels)
        assertEquals(latin.xSpans.map { it.text }, arabic.xSpans.map { it.text })
        assertEquals(latin.ySpans.map { it.text }, arabic.ySpans.map { it.text })
        assertEquals(latin.xOverallMm, arabic.xOverallMm, 1e-9)
    }
}
