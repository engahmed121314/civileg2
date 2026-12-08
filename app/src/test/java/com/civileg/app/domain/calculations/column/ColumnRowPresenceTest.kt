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
 * Two rows that must be present for the inputs a caller passes when it enters no bracing condition and no end condition,
 * which is what the engine's older callers and tests do.
 *
 * Both were reported by master tests after the slenderness inputs were added: one row vanished, and one warning carried a
 * phrase that must not appear in a user-visible string.
 */
class ColumnRowPresenceTest {

    private val engine = testCalculatorEngine()

    @Test
    fun theTable68RowIsPrintedForAColumnAboveTheCeiling() {
        // Braced, pinned/pinned: alpha 10 and 10. Eq 6-33a gives Ho (0.7 + 0.05 x 20) = 1.70 x 9500 = 16150 mm and
        // 6-33b gives Ho (0.85 + 0.05 x 10) = 1.35 x 9500 = 12825 mm; the smaller governs, and Eq 6-33 prints each
        // <= H0 (clause 6-4-5-1), so He is capped at Ho = 9500 mm rather than 12825. lambda_b = 9500/300 = 31.667 > the
        // braced ceiling of 30. The 42.75 this test used to expect is the uncapped 12825/300, which the cap does not allow.
        // The basis line this test asserts therefore states He = 9500 mm and not 12825: the cap applies, so the assertion
        // states the capped He the clause requires, rather than following whatever number the engine happens to print.
        val r = engine.designColumn(
            width = 300.0, depth = 400.0, pu = 800.0, mx = 50.0, my = 0.0,
            fcu = 30.0, fy = 400.0, code = DesignCode.ECP,
            clearHeight = 9500.0, autoOptimize = false, manualNumBars = 8, preferredDiameter = 16,
            autoIncludeSelfWeight = false,
            bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
        )
        val row = r.safetyChecks.firstOrNull { it.name.contains("Table 6-8") }
        assertNotNull("the Table 6-8 row must be printed, not dropped", row)
        assertEquals(31.666666666666668, row!!.value, 0.01)
        assertEquals(30.0, row.limit, 1e-9)
        assertFalse(row.isSafe)
        assertFalse(r.isSafe)
        assertNotNull("and the Slenderness row is printed too", r.safetyChecks.firstOrNull { it.name == "Slenderness" })
        assertTrue("the failure is stated in the warnings", r.warnings.any { it.contains("Table 6-8") })
        // A slender column above the ceiling must read as a FAIL at the top of the list, in the same shape as every other
        // FAIL on the page, not only as a row further down.
        assertTrue(
            "the failure leads the warnings with the FAIL: slenderness prefix",
            r.warnings.any { it.startsWith("FAIL: slenderness") }
        )
        assertTrue(
            "and the basis it was checked on is stated in the same list: the entered pair and the He it produced",
            r.warnings.any { it.contains("He = 9500 mm") && it.contains("Eq 6-33") }
        )
    }

    @Test
    fun noRowOrWarningUsesTheBannedPhraseWhenTheAxialFormulaDoesNotApply() {
        // Pu 600 kN, Mx 90 kN.m on 300x300: e = 150 mm, above the Eq 4-12-a limit of 20 mm, so no axial capacity is printed.
        val r = engine.designColumn(
            width = 300.0, depth = 300.0, pu = 600.0, mx = 90.0, my = 0.0,
            fcu = 25.0, fy = 420.0, code = DesignCode.ECP, autoIncludeSelfWeight = false,
            bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0
        )
        assertFalse(r.axialAssessed)
        assertEquals(0.0, r.axialCapacity, 1e-9)
        assertTrue(r.warnings.any { it.contains("Eq 4-12-a covers") && it.contains("no axial capacity is derived") })
        assertTrue(
            "no NOT ASSESSED wording on the page",
            r.warnings.none { it.contains("NOT ASSESSED") || it.contains("not assessed", ignoreCase = true) }
        )
        assertTrue(
            "and none in the calculation steps either",
            r.calculationSteps.none { it.result.contains("NOT ASSESSED") || it.formulaWithValues.contains("NOT ASSESSED") }
        )
    }
}
