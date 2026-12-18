package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The ratio the drawing prints is the table's own number, and an element without one draws nothing. */
class PlanDrawingRatioTest {

    private val col = ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
    private val state = PlanState(grid = GridSpec(listOf(5000.0), listOf(4000.0)), columnTypes = listOf(col))
        .place(PlanElementKind.COLUMN, "CT1", 0, 0)

    private val sizes = mapOf("CT1" to (300.0 to 600.0))

    @Test
    fun theDrawingCarriesTheRatiosItIsGiven() {
        val d = PlanDrawing.of(state, sizes, emptyMap(), utilizations = mapOf("C1" to 0.8234))
        assertEquals(0.8234, d.elements.single().utilization ?: 0.0, 0.0)
        assertEquals("0.82", d.elements.single().ratioText)
    }

    @Test
    fun anElementWithNoRatioDrawsNothing() {
        val d = PlanDrawing.of(state, sizes, emptyMap(), utilizations = mapOf("C1" to null))
        assertNull(d.elements.single().utilization)
        assertNull(d.elements.single().ratioText)
        // The mark is still the mark: a missing ratio must not change what the element is called.
        assertEquals("C1", d.elements.single().pageLabel)
    }

    @Test
    fun anElementTheTableHasNoRowForHasNoRatio() {
        val d = PlanDrawing.of(state, sizes, emptyMap())
        assertNull(d.elements.single().ratioText)
    }

    @Test
    fun theRatioIsFormattedTheSameWayTheTablePrintsIt() {
        assertEquals("0.90", PlanDrawing.ratioFmt(0.9))
        assertEquals("1.00", PlanDrawing.ratioFmt(1.0))
        assertEquals("0.63", PlanDrawing.ratioFmt(0.6272))
    }
}
