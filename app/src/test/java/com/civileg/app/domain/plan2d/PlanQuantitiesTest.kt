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

    private fun state(vararg nodes: Pair<Int, Int>): PlanState {
        var s = PlanState(grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)), columnTypes = listOf(col))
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
        // The design still runs at the type's clear height (3000 mm); the plan's schedule and
        // quantities are for the neck, the default site neck height of 1000 mm.
        val expected = BbsGenerator.generateColumnBbs("C1", r, 1000.0).sumOf { it.totalWeightKg }
        assertEquals(expected, q.compute(state(0 to 0)).totalBbsSteelKg, 1e-9)
    }

    @Test fun `neck height drives the column concrete and formwork rows`() {
        val t = q.compute(state(0 to 0))
        val row = t.elements.single()
        // 300 x 600 mm column, 1000 mm neck.
        assertEquals(0.3 * 0.6 * 1.0, row.concreteM3, 1e-9)
        assertEquals(2 * (0.3 + 0.6) * 1.0, row.formworkM2, 1e-9)
        val steel = row.boq.single { it.unit == "kg" }
        assertEquals(row.bbsSteelKg, steel.quantity, 1e-9)
    }

    @Test fun `site inputs add excavation backfill and blinding rows to a footing`() {
        val ftg = FootingTypeDef("FT1", "FT1", 1200.0, 850.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)
        val s = PlanState(
            grid = GridSpec(listOf(5000.0), listOf(4000.0)),
            footingTypes = listOf(ftg),
            site = PlanSiteInputs(excavationDepthMm = 1500.0, workingSpaceMm = 500.0, blindingThicknessMm = 100.0)
        ).place(PlanElementKind.FOOTING, "FT1", 0, 0)
        val t = q.compute(s)
        assertTrue(t.complete)
        val row = t.elements.single()
        assertTrue(row.excavationM3 > 0.0)
        assertTrue(row.blindingM3 > 0.0)
        // Backfill is its own line: excavation minus footing concrete minus blinding.
        assertEquals(row.excavationM3 - row.concreteM3 - row.blindingM3, row.backfillM3, 1e-9)
        assertEquals(row.excavationM3, t.totalExcavationM3, 1e-9)
        assertEquals(row.boq, t.boqItems)
    }

    @Test fun `default site inputs add no site rows`() {
        val ftg = FootingTypeDef("FT1", "FT1", 1200.0, 850.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)
        val s = PlanState(
            grid = GridSpec(listOf(5000.0), listOf(4000.0)),
            footingTypes = listOf(ftg)
        ).place(PlanElementKind.FOOTING, "FT1", 0, 0)
        val row = q.compute(s).elements.single()
        assertEquals(0.0, row.excavationM3, 0.0)
        assertEquals(0.0, row.backfillM3, 0.0)
        assertEquals(0.0, row.blindingM3, 0.0)
    }

    @Test fun `invalid type shows a failure and adds nothing`() {
        val bad = col.copy(id = "CT1", widthMm = -1.0)
        val s = PlanState(grid = GridSpec(listOf(5000.0), listOf(4000.0)), columnTypes = listOf(bad))
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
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
}
