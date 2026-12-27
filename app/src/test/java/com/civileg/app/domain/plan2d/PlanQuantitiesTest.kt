// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test

/**
 * These tests check that the table reads the engine's results and does not recompute them.
 * They are consistency checks against the engine, not independent hand calculations.
 */
class PlanQuantitiesTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val q = PlanQuantities(engine)
    private val col = ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)

    // One storey of 3.60 m with a 0.60 m structural depth: the design sees a 3.00 m clear height and the bars
    // run the 3.60 m the storey actually is. Both numbers are the engineer's, so both are in the test.
    private val storey = Storey(1, 3600.0, 600.0)

    private fun state(vararg nodes: Pair<Int, Int>): PlanState {
        var s = PlanState(
            grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)),
            storeys = listOf(storey),
            activeStoreyId = 1,
            columnTypes = listOf(col)
        )
        nodes.forEach { s = s.place(PlanElementKind.COLUMN, "CT1", it.first, it.second) }
        return s
    }

    @Test fun `two identical columns total exactly twice one column`() {
        val one = q.compute(state(0 to 0))
        val two = q.compute(state(0 to 0, 1 to 0))
        assertTrue(one.complete && two.complete)
        assertEquals(2 * one.totalBbsSteelKg, two.totalBbsSteelKg, 1e-9)
        assertEquals(2 * one.totalConcreteM3, two.totalConcreteM3, 1e-9)
        assertEquals(2, two.elements.size)
    }

    @Test fun `steel equals the BbsGenerator weight of the engine result`() {
        val r = engine.designColumn(width = 300.0, depth = 600.0, pu = 1200.0, fcu = 30.0, fy = 400.0,
            code = DesignCode.ECP, clearHeight = 3000.0)
        // The plan passes the strengths its column type carries, so the lap is issued here too.
        // The bars run the storey's physical height; the design above used the 3.00 m clear height.
        val expected = BbsGenerator.generateColumnBbs("C1", r, 3600.0, fcuMpa = col.fcuMpa, fyMpa = col.fyMpa)
            .sumOf { it.totalWeightKg }
        assertEquals(expected, q.compute(state(0 to 0)).totalBbsSteelKg, 1e-9)
    }

    @Test fun `invalid type shows a failure and adds nothing`() {
        val bad = col.copy(id = "CT1", widthMm = -1.0)
        val s = PlanState(
            grid = GridSpec(listOf(5000.0), listOf(4000.0)),
            storeys = listOf(storey),
            activeStoreyId = 1,
            columnTypes = listOf(bad)
        ).place(PlanElementKind.COLUMN, "CT1", 0, 0)
        val t = q.compute(s)
        assertFalse(t.complete)
        assertEquals(1, t.failures.size)
        assertEquals(0.0, t.totalBbsSteelKg, 0.0)
        assertTrue(t.elements.isEmpty())
    }

    @Test fun `diameter summary weights add up to the total`() {
        val t = q.compute(state(0 to 0, 1 to 1))
        assertEquals(t.totalBbsSteelKg, t.byDiameter.sumOf { it.weightKg }, 1e-9)
    }

    /**
     * A plan with a grid and nothing placed has no quantity to total. The page prints a sentence for it
     * instead of a total row of zeros, so the table has to be able to say which case it is in.
     */
    @Test fun `a plan with nothing placed has nothing to total`() {
        val t = q.compute(PlanState(
            grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0)),
            columnTypes = listOf(col)
        ))
        assertTrue(t.elements.isEmpty())
        assertTrue(t.byDiameter.isEmpty())
        assertTrue(t.complete)
        assertTrue(t.nothingPlaced)
    }

    /**
     * A placed type that failed to design is not an empty plan: it has a failure to report, and the page
     * shows that failure rather than claiming nothing was placed.
     */
    @Test fun `a placed type that fails is not an empty plan`() {
        val bad = col.copy(widthMm = -1.0)
        val s = PlanState(
            grid = GridSpec(listOf(5000.0), listOf(4000.0)),
            storeys = listOf(storey),
            activeStoreyId = 1,
            columnTypes = listOf(bad)
        ).place(PlanElementKind.COLUMN, "CT1", 0, 0)
        val t = q.compute(s)
        assertTrue(t.elements.isEmpty())
        assertFalse(t.nothingPlaced)
    }

    @Test fun `one placed element is not an empty plan`() {
        assertFalse(q.compute(state(0 to 0)).nothingPlaced)
    }
}
