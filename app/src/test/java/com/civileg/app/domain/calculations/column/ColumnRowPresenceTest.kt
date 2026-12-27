// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rows a column carries when the bracing condition and the end condition were not entered, and the same rows when
 * they were.
 *
 * Both were reported by master tests after the slenderness inputs were added: one row vanished, and one warning carried a
 * phrase that must not appear in a user-visible string. The refusal that came later dropped the ceiling row again, which
 * is the same defect in a new place: a check that was not made has to say so, not disappear.
 */
class ColumnRowPresenceTest {

    private val engine = testCalculatorEngine()

    @Test
    fun theTable68RowIsPrintedWhenNoBracingConditionWasEntered() {
        // Lu 9500 on a 300 mm side: lambda_b = 9500/300 = 31.67 > the braced Table 6-8 ceiling of 30.
        val r = engine.designColumn(
            width = 300.0, depth = 400.0, pu = 800.0, mx = 50.0, my = 0.0,
            fcu = 30.0, fy = 400.0, code = DesignCode.ECP,
            clearHeight = 9500.0, autoOptimize = false, manualNumBars = 8, preferredDiameter = 16,
            autoIncludeSelfWeight = false
        )
        val row = r.safetyChecks.firstOrNull { it.name.contains("Table 6-8") }
        assertNotNull("the Table 6-8 row must be printed, not dropped", row)
        assertTrue("and it must say the check did not run", row!!.notAssessed)
        assertTrue(
            "naming the input that is missing, in the words the engineer reads",
            row.reason.orEmpty().contains("bracing condition")
        )
        assertFalse("a check that did not run is never a pass", row.isSafe)
        assertFalse(r.isSafe)
        val slenderness = r.safetyChecks.firstOrNull { it.name == "Slenderness" }
        assertNotNull("and the Slenderness row is printed too", slenderness)
        assertTrue("also as a check that did not run", slenderness!!.notAssessed)
        assertFalse("never a pass on a length that was not formed", slenderness.isSafe)
        assertTrue(
            "the warning says the column was not designed",
            r.warnings.any { it.startsWith("Not designed:") }
        )
    }

    @Test
    fun theCeilingRowCarriesItsNumbersOnceTheInputsAreEntered() {
        // The same column with the bracing condition and the end condition entered: He = Ho = 9500 mm, lambda = 31.67,
        // above the braced Table 6-8 ceiling of 30. The row carries the numbers, and the basis is stated in words.
        val r = engine.designColumn(
            width = 300.0, depth = 400.0, pu = 800.0, mx = 50.0, my = 0.0,
            fcu = 30.0, fy = 400.0, code = DesignCode.ECP,
            clearHeight = 9500.0, autoOptimize = false, manualNumBars = 8, preferredDiameter = 16,
            autoIncludeSelfWeight = false,
            bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
        )
        val row = r.safetyChecks.first { it.name.contains("Table 6-8") }
        assertFalse("a check that ran is not marked as one that did not", row.notAssessed)
        assertEquals(31.67, row.value, 0.01)
        assertEquals(30.0, row.limit, 1e-9)
        assertFalse(row.isSafe)
        assertFalse(r.isSafe)
        // A slender column above the ceiling must read as a FAIL at the top of the list, in the same shape as every other
        // FAIL on the page, not only as a row further down.
        assertTrue(
            "the failure leads the warnings with the FAIL: slenderness prefix",
            r.warnings.any { it.startsWith("FAIL: slenderness") }
        )
        assertTrue(
            "and the basis it was checked on is stated in words, not only by clause number",
            r.warnings.any { it.contains("(braced)") }
        )
    }

    @Test
    fun noRowOrWarningUsesTheBannedPhraseWhenTheAxialFormulaDoesNotApply() {
        // Pu 600 kN, Mx 90 kN.m on 300x300: e = 150 mm, above the Eq 4-12-a limit of 20 mm, so no axial capacity is printed.
        val r = engine.designColumn(
            width = 300.0, depth = 300.0, pu = 600.0, mx = 90.0, my = 0.0,
            fcu = 25.0, fy = 420.0, code = DesignCode.ECP, autoIncludeSelfWeight = false
        )
        assertFalse(r.axialAssessed)
        assertEquals(0.0, r.axialCapacity, 1e-9)
        assertTrue(r.warnings.any { it.contains("Eq 4-12-a covers") && it.contains("no axial capacity is derived") })
        assertTrue(
            "no NOT ASSESSED wording on the page",
            r.warnings.none { it.contains("NOT ASSESSED") || it.contains("not assessed", ignoreCase = true) }
        )
        // The warning assertion above is about a different list; a none {} over the steps is true of no steps at all.
        assertTrue("the column must emit its calculation steps: ${r.calculationSteps.map { it.title }}",
            r.calculationSteps.isNotEmpty())
        assertTrue(
            "and none in the calculation steps either",
            r.calculationSteps.none { it.result.contains("NOT ASSESSED") || it.formulaWithValues.contains("NOT ASSESSED") }
        )
    }
}
