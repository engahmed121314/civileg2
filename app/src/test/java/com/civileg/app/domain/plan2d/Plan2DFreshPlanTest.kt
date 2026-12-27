// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A fresh plan has no grid, draws nothing, and cannot be placed on until the engineer enters his own bays.
 *
 * The page used to open on three 5000 bays and two 4000 bays that nobody typed. On 12 December those numbers were read
 * as the engineer's own plot, and a number the user did not enter must never reach a drawing or a check. He described
 * the page as starting from the projection where he enters the plot's inputs, so a plot already on it contradicts his
 * own description of the page.
 *
 * The assertions are on the model and the drawing description, not on the screen: a drawing with no grid has no lines,
 * no dimension chains and no elements, and the same drawing description feeds the page and the exported sheet, so this
 * covers both surfaces.
 */
class Plan2DFreshPlanTest {

    private val col = ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)

    @Test
    fun `a fresh plan holds no grid`() {
        assertTrue("a new plan must not carry bays nobody entered", PlanState().grid.isEmpty)
    }

    @Test
    fun `a fresh plan draws no lines, no dimensions and no elements`() {
        val drawing = PlanDrawing.of(PlanState(), emptyMap(), emptyMap())
        assertTrue(drawing.xLinesMm.isEmpty())
        assertTrue(drawing.yLinesMm.isEmpty())
        assertTrue(drawing.xSpans.isEmpty())
        assertTrue(drawing.ySpans.isEmpty())
        assertTrue(drawing.xLabels.isEmpty())
        assertTrue(drawing.elements.isEmpty())
        assertEquals(0.0, drawing.xOverallMm, 0.0)
        assertEquals(0.0, drawing.yOverallMm, 0.0)
    }

    @Test
    fun `nothing can be placed before a grid is entered`() {
        val fresh = PlanState(columnTypes = listOf(col))
        val after = fresh.place(PlanElementKind.COLUMN, "CT1", 0, 0)
        assertTrue("the tap must place nothing on a plan with no grid", after.elements.isEmpty())
        assertEquals("and it must not invent an element id either", fresh.nextId, after.nextId)
    }

    @Test
    fun `the grid he enters is the one the drawing dimensions`() {
        val typed = GridSpec(listOf(6200.0, 4800.0), listOf(4100.0))
        assertFalse(typed.isEmpty)
        val drawing = PlanDrawing.of(PlanState(grid = typed), emptyMap(), emptyMap())
        assertEquals(listOf("6.20", "4.80"), drawing.xSpans.map { it.text })
        assertEquals(listOf("4.10"), drawing.ySpans.map { it.text })
        assertEquals(11000.0, drawing.xOverallMm, 1e-9)
        assertEquals(listOf("A", "B", "C"), drawing.xLabels)
    }

    @Test
    fun `the exporter refuses a plan with no grid, by name`() {
        // The builder used to read xs.first() and ys.last() without asking whether there was a grid, so an empty one
        // surfaced as a NoSuchElementException from a line that says nothing about the grid. It refuses now, and says
        // what is missing, for every caller and not only the page.
        val builder = PlanDxfBuilder(PlanState(), emptyMap(), emptyMap())
        val refused = assertThrows(IllegalArgumentException::class.java) {
            DxfExporter().renderToString(builder)
        }
        assertTrue("the refusal must name the grid", refused.message.orEmpty().contains("no grid"))
    }

    @Test
    fun `a fresh plan survives the stored form without gaining a grid`() {
        val back = Plan2DPersistence.stateOf(Plan2DPersistence.snapshotOf(PlanState()))
        assertTrue("an empty grid must round trip as empty, not as a default", back.grid.isEmpty)
    }
}
