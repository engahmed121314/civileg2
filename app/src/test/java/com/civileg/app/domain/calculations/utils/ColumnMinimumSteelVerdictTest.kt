package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The minimum-steel verdict the columns page prints, pinned at the path that prints it.
 *
 * ECP 203 6-4-7 (أ) gives the minimum longitudinal steel as 0.80 per cent of the required concrete area within
 * Table 6-7 and (0.25 + 0.052 lambda_b) per cent above it (Eq 6-49), never below 0.60 per cent of the actual section
 * area. The design path was moved to that rule; this check was not, and kept reading a flat 0.80 per cent from the
 * engine's override. One column therefore carried two definitions of its own minimum, and the one that printed PASS
 * was the flat one: a slender column holding steel between the code's minimum and 0.80 per cent was reported as
 * passing its minimum on steel the code refuses. Too little steel is the unsafe direction of this clause.
 *
 * EcpMinSteelSlendernessTest holds the design path. Nothing held this one, so nothing would have caught it going back.
 * The case below is a 300 x 300 mm ECP column, 6.0 m clear and braced with fully fixed ends, entered at four D16 bars:
 * 804 mm2 against 0.80 per cent = 720 mm2 and the slender minimum above both of them.
 */
class ColumnMinimumSteelVerdictTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test
    fun `a slender ECP column reports the code's minimum, not a flat 0-80 per cent, and steel under it reads unsafe`() {
        val result = engine.designColumn(
            width = 300.0, depth = 300.0, pu = 600.0, fcu = 30.0, fy = 400.0,
            code = DesignCode.ECP, clearHeight = 6000.0,
            bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0,
            manualNumBars = 4, preferredDiameter = 16
        )
        val ag = 300.0 * 300.0
        val lambda = result.slenderness
        assertTrue(
            "the case is meant to be slender: a 300 mm section at 6.0 m clear and fixed ends, lambda = $lambda",
            result.isSlender && lambda != null
        )
        val codeMin = EcpColumnRules.minSteelArea(
            requiredConcreteArea = ag, actualArea = ag, slender = true, lambdaB = lambda!!
        )
        assertEquals(
            "the reported minimum is the rule's number for this member's lambda, not the stocky 0.80 per cent",
            codeMin, result.minReinforcementArea, 1e-6
        )
        assertTrue(
            "and it is above the flat 0.80 per cent = ${0.008 * ag} mm2, or this case proves nothing",
            result.minReinforcementArea > 0.008 * ag + 1e-6
        )
        assertTrue(
            "the entered steel ${result.reinforcementArea} mm2 sits under the code's minimum ${result.minReinforcementArea} mm2",
            result.reinforcementArea < result.minReinforcementArea - 1e-6
        )
        assertFalse(
            "a column under its own code minimum must not read safe: ${result.codeNotes}",
            result.isSafe
        )
    }
}
