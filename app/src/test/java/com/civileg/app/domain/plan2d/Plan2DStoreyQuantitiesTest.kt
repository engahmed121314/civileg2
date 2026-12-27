// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test

/**
 * What the storeys do to the quantities.
 *
 * A column runs through every storey, so its volumes are the sum over the storeys of his section over his storey
 * height, and each storey is designed at its own clear height. A storey with no structural depth still gives its
 * volumes, and its row says which storey stopped the slenderness and the steel.
 */
class Plan2DStoreyQuantitiesTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val q = PlanQuantities(engine)
    private val col = ColumnTypeDef("CT1", "COL 300x600", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
    private val ftg = FootingTypeDef("FT1", "FTG", 1200.0, 850.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)

    private fun base(vararg storeys: Storey): PlanState = PlanState(
        grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0)),
        storeys = storeys.toList(),
        activeStoreyId = storeys.firstOrNull()?.id,
        columnTypes = listOf(col),
        footingTypes = listOf(ftg)
    )

    private fun withColumn(s: PlanState) = s.place(PlanElementKind.COLUMN, "CT1", 0, 0)

    private fun withFooting(s: PlanState) = s.place(PlanElementKind.FOOTING, "FT1", 1, 0)

    @Test
    fun `a column with no storey is blocked, and the table says why`() {
        val t = q.compute(withColumn(base()))

        assertEquals(PlanQuantities.BLOCKED_NO_STOREY, t.blockedReason)
        assertFalse(t.complete)
        assertTrue(t.elements.isEmpty())
        assertEquals(0.0, t.totalConcreteM3, 0.0)
    }

    @Test
    fun `one storey gives the section over the storey height`() {
        val t = q.compute(withColumn(base(Storey(1, 3000.0, 600.0))))

        assertTrue(t.complete)
        assertEquals(1, t.elements.size)
        val row = t.elements[0]
        assertEquals("C1", row.mark)
        // 0.30 x 0.60 x 3.00 m of concrete, and four faces over 3.00 m of formwork.
        assertEquals(0.54, row.concreteM3, 1e-9)
        assertEquals(5.4, row.formworkM2, 1e-9)
        assertTrue(row.bbsSteelKg > 0.0)
        assertEquals(1, row.storeyCount)
        assertEquals(3000.0, row.heightMm, 0.0)
        assertNull(row.reason)
    }

    @Test
    fun `two storeys double the column's quantities and the row says it covers both`() {
        val one = q.compute(withColumn(base(Storey(1, 3000.0, 600.0))))
        val two = q.compute(withColumn(base(Storey(1, 3000.0, 600.0), Storey(2, 3000.0, 600.0))))

        assertEquals(2 * one.totalConcreteM3, two.totalConcreteM3, 1e-9)
        assertEquals(2 * one.totalFormworkM2, two.totalFormworkM2, 1e-9)
        assertEquals(2 * one.totalBbsSteelKg, two.totalBbsSteelKg, 1e-9)
        assertEquals(1, two.elements.size) // one row for the column, covering both storeys
        assertEquals(2, two.elements[0].storeyCount)
        assertEquals(6000.0, two.elements[0].heightMm, 0.0)
    }

    @Test
    fun `a storey with no structural depth keeps its volumes and names itself`() {
        val t = q.compute(withColumn(base(Storey(1, 3000.0, null))))

        assertFalse(t.complete)
        assertEquals(1, t.elements.size)
        val row = t.elements[0]
        // The volumes are geometry from his section and his storey height, so they stand.
        assertEquals(0.54, row.concreteM3, 1e-9)
        assertEquals(5.4, row.formworkM2, 1e-9)
        // Slenderness and steel are not computed, and the row says which storey stopped them.
        assertEquals(0.0, row.bbsSteelKg, 0.0)
        assertFalse(row.designConfirmed)
        assertNotNull(row.reason)
        assertTrue(row.reason!!.contains("storey 1"))
    }

    @Test
    fun `a second storey without a depth is named as well`() {
        val t = q.compute(withColumn(base(Storey(1, 3000.0, 600.0), Storey(2, 3000.0, null))))

        val row = t.elements[0]
        assertTrue(row.reason!!.contains("storey 2"))
        // The first storey still designed, so it carries steel; the row is short only for the second.
        assertTrue(row.bbsSteelKg > 0.0)
        assertFalse(row.designConfirmed)
        assertEquals(1.08, row.concreteM3, 1e-9)
    }

    @Test
    fun `a footing needs no storey`() {
        val t = q.compute(withFooting(base()))

        assertNull(t.blockedReason)
        assertTrue(t.complete)
        assertEquals(1, t.elements.size)
        assertEquals(PlanElementKind.FOOTING, t.elements[0].kind)
        assertTrue(t.elements[0].concreteM3 > 0.0)
    }
}
