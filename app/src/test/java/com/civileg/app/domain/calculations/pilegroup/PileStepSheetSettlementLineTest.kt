// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-STEP-OMIT-1: a check the engine did not make is not printed on the step sheet at all.
 *
 * The settlement step first printed "δ = 0.0 mm vs 0.0 mm", result "Exceeds allowable", CHECK_FAIL when Es
 * or the allowable settlement was missing (the default page has both blank), and then NOT ASSESSED / INFO
 * once the failure was fixed - a row for a check that was never made. The row is gone now, and the step
 * numbers stay consecutive because they are taken from the list order.
 *
 * Hand-derivable without the app: PileInput() has soilModulusEsMpa 0.0 and allowableSettlementMm 0.0, so
 * there is no settlement to compare. The default page's lateral load is 100 kN on clay, so the lateral row
 * does exist. The sheet therefore lists five steps - capacity, group efficiency, pile reinforcement,
 * lateral (per pile), overall safety - numbered 1 to 5, with no settlement row and no gap.
 *
 * With Es 20 MPa and an allowable 25 mm entered the settlement row comes back as step 3 and keeps its own
 * pass/fail; the sheet is then six steps, numbered 1 to 6.
 */
class PileStepSheetSettlementLineTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    @Test
    fun defaultInputPrintsNoSettlementStep() {
        val result = engine.designPileFoundation(PileInput(), DesignCode.ECP)
        assertFalse("the engine must not compute settlement without Es and an allowable", result.settlementResult.computed)
        val steps = result.calculationSteps
        assertTrue("no settlement row may be printed: ${steps.map { it.title }}", steps.none { it.title == "Settlement" })
        assertEquals("capacity, group, reinforcement, lateral, overall", 5, steps.size)
        assertEquals(listOf(1, 2, 3, 4, 5), steps.map { it.stepNumber })
        assertEquals("Pile Reinforcement", steps[2].title)
        assertEquals("Lateral Capacity (per pile)", steps[3].title)
        assertEquals("Overall Safety", steps[4].title)
        assertTrue("no row may carry a not-assessed label", steps.none { it.result == "NOT ASSESSED" })
        assertTrue("no row may carry an INFO status", steps.none { it.status == StepStatus.INFO })
        assertTrue("no zero comparison may be printed", steps.none { it.formulaWithValues.contains("0.0 mm vs") })
    }

    @Test
    fun aComputedSettlementKeepsItsVerdictAndItsPlace() {
        // Es 20 MPa and allowable 25 mm entered: the row is computed and keeps a real pass/fail.
        val result = engine.designPileFoundation(
            PileInput(soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0), DesignCode.ECP
        )
        assertTrue(result.settlementResult.computed)
        val steps = result.calculationSteps
        assertEquals(6, steps.size)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), steps.map { it.stepNumber })
        val step = steps.first { it.title == "Settlement" }
        assertEquals("settlement keeps its place after capacity and group efficiency", 3, step.stepNumber)
        assertTrue("a computed row must print both numbers: ${step.formulaWithValues}",
            step.formulaWithValues.contains(" mm vs ") && step.formulaWithValues.contains(" mm"))
        assertEquals(
            if (result.settlementResult.isOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
            step.status
        )
        assertEquals(result.settlementResult.isOk, step.isPass)
    }

    @Test
    fun rockSocketPrintsNoSettlementStep() {
        val result = engine.designPileFoundation(PileInput(soilType = SoilType.ROCK, cu = 500.0), DesignCode.ECP)
        assertFalse(result.settlementResult.computed)
        val steps = result.calculationSteps
        assertTrue("no settlement row for a rock socket: ${steps.map { it.title }}", steps.none { it.title == "Settlement" })
        assertEquals((1..steps.size).toList(), steps.map { it.stepNumber })
        assertTrue(steps.none { it.status == StepStatus.INFO })
    }
}
