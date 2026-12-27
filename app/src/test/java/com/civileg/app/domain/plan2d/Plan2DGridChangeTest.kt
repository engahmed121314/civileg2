// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Test

/**
 * A grid the engineer retypes must not take placed elements with it in silence.
 *
 * `withGrid` is the whole rule: the elements that no longer sit on a line the new grid has are removed, and their
 * marks come back so the page can name them. Everything here is on that one function.
 */
class Plan2DGridChangeTest {

    private val col = ColumnTypeDef("CT1", "COL 300x600", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
    private val foot = FootingTypeDef("FT1", "F 1.5x1.5", 1200.0, 900.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)

    private fun grid(xs: List<Double>, ys: List<Double>) = GridSpec(xs, ys)

    private fun stateWith(vararg nodes: Pair<Int, Int>): PlanState {
        var s = PlanState(
            grid = grid(listOf(5000.0, 5000.0, 5000.0), listOf(4000.0, 4000.0, 4000.0)),
            columnTypes = listOf(col),
            footingTypes = listOf(foot)
        )
        nodes.forEach { s = s.place(PlanElementKind.COLUMN, "CT1", it.first, it.second) }
        return s
    }

    @Test
    fun `a grid that keeps every node removes nothing and says nothing`() {
        val before = stateWith(0 to 0, 1 to 0, 2 to 0)
        val change = before.withGrid(grid(listOf(6000.0, 6000.0, 6000.0), listOf(4500.0, 4500.0, 4500.0)))

        assertEquals(emptyList<String>(), change.removedMarks)
        assertEquals(before.elements, change.state.elements)
        assertEquals(listOf(6000.0, 6000.0, 6000.0), change.state.grid.xSpansMm)
    }

    @Test
    fun `a smaller grid removes the elements off it and names their marks`() {
        // Three spans give four X lines (0..3); C1, C2, C3 sit on 0, 1, 2. One span gives two lines, 0 and 1,
        // so C3 on line 2 no longer has a node and goes.
        val before = stateWith(0 to 0, 1 to 0, 2 to 0)
        val change = before.withGrid(grid(listOf(5000.0), listOf(4000.0, 4000.0, 4000.0)))

        assertEquals(listOf("C3"), change.removedMarks)
        assertEquals(listOf(1, 2), change.state.elements.map { it.id })
        assertEquals(2, change.state.elements.size)
    }

    @Test
    fun `every element left sits on the new grid`() {
        val before = stateWith(0 to 0, 1 to 1, 2 to 2)
        val change = before.withGrid(grid(listOf(5000.0, 5000.0), listOf(4000.0)))

        // Two X spans keep lines 0..2 and one Y span keeps 0..1, so only the element on (2, 2) loses its node.
        assertEquals(listOf("C3"), change.removedMarks)
        assertEquals(listOf("C1", "C2"), change.state.elements.map { change.state.markOf(it) })
        assertTrue(change.state.elements.all { change.state.grid.contains(it.gridI, it.gridJ) })
    }

    @Test
    fun `the marks are the ones he saw before the change, not the ones left after it`() {
        // C1 at (0,0) survives, C2 at (1,0) survives, C3 at (2,0) is removed. The notice must say C3, the mark he
        // read on the canvas, not a number recounted from the two that remain.
        val before = stateWith(0 to 0, 1 to 0, 2 to 0)
        val change = before.withGrid(grid(listOf(5000.0), listOf(4000.0)))

        assertEquals(listOf("C3"), change.removedMarks)
        assertEquals(listOf("C1", "C2"), change.state.elements.map { change.state.markOf(it) })
    }

    @Test
    fun `a footing and a column on the same lost node are both named`() {
        var s = stateWith(2 to 2)
        s = s.place(PlanElementKind.FOOTING, "FT1", 2, 2)
        assertEquals(2, s.elements.size)

        val change = s.withGrid(grid(listOf(5000.0), listOf(4000.0)))

        assertEquals(setOf("C1", "F1"), change.removedMarks.toSet())
        assertTrue(change.state.elements.isEmpty())
    }

    @Test
    fun `a grid with no spans removes every element and names all of them`() {
        val before = stateWith(0 to 0, 1 to 0)
        val change = before.withGrid(grid(emptyList(), emptyList()))

        assertEquals(listOf("C1", "C2"), change.removedMarks)
        assertTrue(change.state.elements.isEmpty())
        assertEquals(emptyList<Double>(), change.state.grid.xSpansMm)
    }
}
