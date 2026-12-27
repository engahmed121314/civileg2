// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A column is not designed without the bracing condition and the end condition: they decide He, He decides the
 * slenderness, and the slenderness decides whether a second-order moment exists at all. The guard matters because the
 * refusal is one boolean that decides whether steel is computed, and nothing else would fail if it were dropped.
 */
class ColumnNotDesignedTest {

    private val engine = testCalculatorEngine()

    private fun design(bracing: ColumnBracing?, alpha1: Double?, alpha2: Double?): CalculatorEngine.ColumnResult =
        engine.designColumn(
            width = 400.0, depth = 400.0, pu = 1500.0, fcu = 30.0, fy = 420.0, code = DesignCode.ECP,
            clearHeight = 3000.0, bracing = bracing, alpha1 = alpha1, alpha2 = alpha2
        )

    @Test
    fun aColumnWithNeitherInputIsNotDesigned() {
        val r = design(bracing = null, alpha1 = null, alpha2 = null)
        assertFalse("no bracing and no end condition: the row is not assessed", r.slendernessAssessed)
        assertFalse("and the verdict is not safe", r.isSafe)
        assertFalse("no second-order moment may be claimed on an assumed bracing condition", r.isSlender)
        val en = r.warningsEn.orEmpty()
        assertTrue("the warning must say the column was not designed", en.any { it.startsWith("Not designed:") })
        assertTrue("and must name the bracing condition", en.any { it.contains("bracing condition") })
        assertTrue("and must name the end condition", en.any { it.contains("end condition") })
        assertTrue("and must say nothing was assumed in their place", en.any { it.contains("Nothing is assumed") })
    }

    @Test
    fun theSameColumnWithBothInputsIsDesigned() {
        val r = design(bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0)
        assertTrue(r.slendernessAssessed)
        assertTrue("nothing refuses it once the inputs are there", r.warningsEn.orEmpty().none { it.startsWith("Not designed:") })
    }

    @Test
    fun anAxialCapacityThatWasNotDerivedIsNeverPrintedAsANumber() {
        // e = sqrt(mx^2 + my^2) / Pu = sqrt(30^2 + 30^2) * 1000 / 200 = 212 mm, far outside Eq 4-12-a's max(0.05t, 20 mm)
        val r = engine.designColumn(
            width = 300.0, depth = 600.0, pu = 200.0, mx = 30.0, my = 30.0, fcu = 30.0, fy = 420.0,
            code = DesignCode.ECP, clearHeight = 3000.0,
            bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0
        )
        assertFalse("Eq 4-12-a does not cover this eccentricity", r.axialAssessed)
        assertEquals("not assessed, never a formatted zero", "Not assessed", r.axialCapacityLabel)
    }
}
