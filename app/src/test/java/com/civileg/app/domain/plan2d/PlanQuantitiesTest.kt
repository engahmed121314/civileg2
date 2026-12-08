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
    private val col = ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)

    private fun state(vararg nodes: Pair<Int, Int>): PlanState {
        var s = PlanState(grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)), columnTypes = listOf(col))
        nodes.forEach { s = s.place(PlanElementKind.COLUMN, "CT1", it.first, it.second) }
        return s
    }

    // The plan model holds no bracing condition and no end condition (ColumnTypeDef: id, name, width, depth, pu, fcu, fy,
    // code, clear height), so every column in a plan is now refused by the engine and the refusal lands in the failure
    // list with the type's name. That is a visible loss of output - a plan column produces no BBS at all until the plan
    // model carries the two inputs - and these two tests pin the loss so it cannot go quiet.
    @Test fun `a plan column is refused and says why, because the plan cannot hold the bracing condition`() {
        val t = q.compute(state(0 to 0))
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
        val t = q.compute(state(0 to 0, 1 to 0))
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

    // Removed with this change, and it must come back with the row that gives ColumnTypeDef its bracing condition and end
    // condition: "steel equals the BbsGenerator weight of the engine result" pinned that the table reads the engine's own
    // result instead of recomputing it, and "diameter summary weights add up to the total" pinned the per-diameter split.
    // Neither has a live path while every plan column is refused, and a comparison of 0 against 0 is a check that cannot
    // fail.
}
