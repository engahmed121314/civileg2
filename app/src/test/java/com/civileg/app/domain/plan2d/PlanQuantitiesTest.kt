package com.civileg.app.domain.plan2d

import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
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

    // The bracing condition and the two end ratios are part of the column type now: the design cannot be made
    // without them and the plan does not choose them. Braced at 1 / 1 is the pair these tests enter - the same
    // pair the column page enters when the engineer picks fixed - fixed - and the refusal tests below take it
    // back out again.
    private val col = ColumnTypeDef(
        "CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP,
        bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0
    )

    private fun stateWith(t: ColumnTypeDef, vararg nodes: Pair<Int, Int>): PlanState {
        var s = PlanState(grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)), columnTypes = listOf(t))
        nodes.forEach { s = s.place(PlanElementKind.COLUMN, t.id, it.first, it.second) }
        return s
    }

    private fun state(vararg nodes: Pair<Int, Int>): PlanState = stateWith(col, *nodes)

    @Test fun `two identical columns total exactly twice one column`() {
        val one = q.compute(state(0 to 0))
        val two = q.compute(state(0 to 0, 1 to 0))
        assertTrue(one.complete && two.complete)
        assertEquals(2 * one.totalBbsSteelKg, two.totalBbsSteelKg, 1e-9)
        assertEquals(2 * one.totalConcreteM3, two.totalConcreteM3, 1e-9)
        assertEquals(2, two.elements.size)
    }

    @Test fun `steel equals the BbsGenerator weight of the engine result`() {
        // The same inputs the plan passes, including the bracing pair, so this compares the table with the
        // engine's own result rather than with a differently designed column.
        val r = engine.designColumn(
            width = 300.0, depth = 600.0, pu = 1200.0, fcu = 30.0, fy = 400.0,
            code = DesignCode.ECP, clearHeight = 3000.0,
            bracing = col.bracing, alpha1 = col.alpha1, alpha2 = col.alpha2
        )
        // The plan passes the strengths its column type carries, so the lap is issued here too.
        val expected = BbsGenerator.generateColumnBbs("C1", r, 3000.0, fcuMpa = col.fcuMpa, fyMpa = col.fyMpa)
            .sumOf { it.totalWeightKg }
        assertEquals(expected, q.compute(state(0 to 0)).totalBbsSteelKg, 1e-9)
    }

    @Test fun `a plan column with no bracing condition is refused and says why`() {
        // A type saved before the model held these inputs reads back with nulls. It must not be designed on a
        // default: the refusal names the missing input and the row adds nothing.
        val t = q.compute(stateWith(col.copy(bracing = null, alpha1 = null, alpha2 = null), 0 to 0))
        assertFalse(t.complete)
        assertEquals(1, t.failures.size)
        assertTrue(
            "the failure has to name the missing input, not just fail",
            t.failures.first().reason.contains("bracing condition")
        )
        assertEquals(0.0, t.totalBbsSteelKg, 0.0)
        assertTrue(t.elements.isEmpty())
    }

    @Test fun `one failure per type, not one per placed column`() {
        // The design is cached per column type, so two placements of CT1 are one refusal, not two.
        val t = q.compute(stateWith(col.copy(bracing = null, alpha1 = null, alpha2 = null), 0 to 0, 1 to 0))
        assertEquals(1, t.failures.size)
        assertEquals(0.0, t.totalBbsSteelKg, 0.0)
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
