package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304 and ACI 318 6.2.5 give a column braced against sidesway the limit 34 + 12(M1/M2), capped at 40, where M1/M2
 * is the smaller factored end moment over the larger and is negative in single curvature. Before the ratio was an
 * input, every non-ECP column was checked against 22 - the criterion's own value at M1/M2 = -1, the end that permits
 * least - so a double-curvature column could never be credited with the limit the clause gives it.
 *
 * These tests pin the three points the criterion has: -1 gives 22, 0 gives 34, and 0.5 reaches the 40 cap; that a
 * blank ratio still gives 22 and says why; and that an unbraced column keeps 22 whatever ratio is entered, because
 * 6.2.5 fixes that limit and the ratio does not enter it.
 */
class ColumnBracedEndMomentRatioTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(bracing: ColumnBracing, ratio: Double?) = engine.designColumn(
        width = 400.0, depth = 400.0, pu = 1000.0, mx = 50.0, my = 0.0, fcu = 30.0, fy = 420.0,
        code = DesignCode.SBC, clearHeight = 4000.0, preferredDiameter = 16, autoOptimize = false,
        manualNumBars = 8, autoIncludeSelfWeight = false, bracing = bracing, endMomentRatio = ratio
    )

    private fun notes(bracing: ColumnBracing, ratio: Double?) = design(bracing, ratio).codeNotes.toString()

    @Test
    fun `single curvature takes the limit to 22`() {
        assertTrue(notes(ColumnBracing.Braced, -1.0), notes(ColumnBracing.Braced, -1.0).contains("Slenderness limit applied: 22.0"))
    }

    @Test
    fun `equal end moments take the limit to 34`() {
        assertTrue(notes(ColumnBracing.Braced, 0.0), notes(ColumnBracing.Braced, 0.0).contains("Slenderness limit applied: 34.0"))
    }

    @Test
    fun `double curvature reaches the 40 cap and stops there`() {
        assertTrue(notes(ColumnBracing.Braced, 0.5), notes(ColumnBracing.Braced, 0.5).contains("Slenderness limit applied: 40.0"))
        assertTrue(notes(ColumnBracing.Braced, 1.0), notes(ColumnBracing.Braced, 1.0).contains("Slenderness limit applied: 40.0"))
    }

    @Test
    fun `a blank ratio keeps 22 and says the criterion was not formed`() {
        val n = notes(ColumnBracing.Braced, null)
        assertTrue(n, n.contains("Slenderness limit applied: 22."))
        assertTrue(n, n.contains("M1/M2 has not been entered"))
    }

    @Test
    fun `an unbraced column keeps 22 whatever ratio is entered`() {
        val n = notes(ColumnBracing.Unbraced, 0.5)
        assertFalse(n, n.contains("Slenderness limit applied"))
    }
}
