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
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-STEP-LAT-1: the pile step sheet printed the entered TOTAL lateral load next to the PER-PILE
 * allowable lateral capacity, in one comparison:
 *
 *   "Hu = 100.0 kN vs Hallow = 481.2 kN"
 *
 * which reads as a 4.8x margin on a case whose real margin is 481.230 / 25.0 = 19.2x. The pass flag was
 * already right (it uses res.lateralUtilizationRatio, which is per pile); only the printed line mixed the
 * two conventions. The line prints the per-pile demand against the per-pile allowable and says "per pile"
 * on both sides.
 *
 * PILE-STEP-LAT-2: the applied demand is H, not Hu. Hu is the ultimate lateral capacity everywhere else on
 * this page (the card prints it, the dragload rows print it), so a line reading "Hu = 25.0 kN" called the
 * applied load a capacity. The row reads "H = 25.0 kN per pile applied vs Hallow = 481.2 kN per pile".
 *
 * Arithmetic for the default input (axial 2000 kN, lateral 100 kN, 4 piles, 600 mm, 15 m, clay):
 *   per-pile lateral demand = 100 / 4 = 25.0 kN
 *   per-pile allowable      = the engine's own Ha (ECP: Hu 1443.689 / FS 3.0 = 481.230 kN)
 * The default page has no settlement row (no Es, no allowable settlement), so this row is step 4 of five:
 * capacity, group efficiency, pile reinforcement, lateral, overall safety.
 *
 * PILE-STEP-OMIT-1: when the engine has no lateral capacity - a rock socket, or a head moment that alone
 * needs more than the pile length - the row is not printed at all. It used to print "Hallow = 0.0" with
 * CHECK_PASS, then NOT ASSESSED / INFO; both were a row for a check that was never made. The step numbers
 * stay consecutive without it.
 */
class PileStepSheetLateralLineTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    @Test
    fun theStepSheetPrintsPerPileDemandAgainstPerPileAllowable() {
        val result = engine.designPileFoundation(PileInput(), DesignCode.ECP)
        val steps = result.calculationSteps
        val step = steps.first { it.title == "Lateral Capacity (per pile)" }
        val line = step.formulaWithValues
        assertTrue("demand must be the total over the pile count: $line", line.contains("H = 25.0 kN per pile applied"))
        assertEquals("H = 25.0 kN per pile applied vs Hallow = 481.2 kN per pile", line)
        assertTrue("both sides must say per pile: $line", line.split("per pile").size - 1 == 2)
        assertTrue("the old total must not appear: $line", !line.contains("H = 100.0"))
        assertTrue("the applied demand must not be called Hu: $line", !line.contains("Hu = "))
        assertEquals(StepStatus.CHECK_PASS, step.status)
        assertEquals("no settlement row on the default page, so lateral is step 4", 4, step.stepNumber)
        assertEquals(listOf(1, 2, 3, 4, 5), steps.map { it.stepNumber })
    }

    @Test
    fun theTitleSaysTheRowIsPerPile() {
        val result = engine.designPileFoundation(PileInput(), DesignCode.ECP)
        val step = result.calculationSteps.first { it.title == "Lateral Capacity (per pile)" }
        assertTrue(step.title.contains("per pile"))
    }

    /**
     * A pile whose head moment alone needs more than its length has no lateral capacity either -
     * lateralClay returns 0 the moment requiredLength(0) exceeds L. Hand-derived threshold and case:
     *   requiredLength at Pt = 0 is 1.5 Bb + sqrt(Mt / (2.25 su Bb)) = 0.9 + sqrt(Mt / 67.5)
     *   it must be <= L = 15 m for any Pt to exist, so Mt <= 67.5 x (15 - 0.9)^2 = 67.5 x 198.81
     *     = 13,419.7 kN.m, i.e. 53,678.7 kN.m total over 4 piles
     *   momentLoad 80000 kN.m gives Mt = 20000: sqrt(20000 / 67.5) = 17.213, and 0.9 + 17.213 = 18.113 m
     *     > 15 m, so there is no Pt and Hu = 0.
     * With no lateral row the sheet is four steps - capacity, group efficiency, pile reinforcement,
     * overall safety - numbered 1 to 4, and the entered demand appears nowhere on it.
     */
    @Test
    fun headMomentAloneExceedingTheLengthPrintsNoLateralStep() {
        val result = engine.designPileFoundation(PileInput(momentLoad = 80000.0), DesignCode.ECP)
        assertEquals("no lateral capacity exists for this head moment", 0.0, result.lateralCapacity, 0.0)
        val steps = result.calculationSteps
        assertTrue("no lateral row may be printed: ${steps.map { it.title }}",
            steps.none { it.title == "Lateral Capacity (per pile)" })
        assertEquals(4, steps.size)
        assertEquals(listOf(1, 2, 3, 4), steps.map { it.stepNumber })
        assertEquals("Overall Safety", steps.last().title)
        assertTrue("no zero capacity may be printed as an allowable",
            steps.none { it.formulaWithValues.contains("Hallow = 0.0") })
        assertTrue("no row may carry a not-assessed label", steps.none { it.result == "NOT ASSESSED" })
        assertTrue("no row may carry an INFO status", steps.none { it.status == StepStatus.INFO })
    }

    /**
     * Rock socket, 100 kN lateral over the default 4 piles. The engine has no FHWA GEC-9 6.5 capacity for
     * rock, so there is nothing to compare 100 / 4 = 25.0 kN against: the row is not printed, and the
     * remaining steps are numbered consecutively.
     */
    @Test
    fun rockSocketPrintsNoLateralStep() {
        val input = PileInput(soilType = SoilType.ROCK, cu = 500.0, lateralLoad = 100.0)
        val result = engine.designPileFoundation(input, DesignCode.ECP)
        assertEquals("the engine must compute no lateral capacity for rock", 0.0, result.lateralCapacity, 0.0)
        val steps = result.calculationSteps
        assertTrue("no lateral row for a rock socket: ${steps.map { it.title }}",
            steps.none { it.title == "Lateral Capacity (per pile)" })
        assertEquals((1..steps.size).toList(), steps.map { it.stepNumber })
        assertTrue(steps.none { it.result == "NOT ASSESSED" })
        assertTrue(steps.none { it.status == StepStatus.INFO })
    }
}
