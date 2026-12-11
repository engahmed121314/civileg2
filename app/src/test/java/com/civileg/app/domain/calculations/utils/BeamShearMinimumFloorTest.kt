package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ECP 203-2025 4-2-2-1-6 with Eq [4-40] puts the minimum web steel at 0.4/fy and not less than 0.15% of b, or 0.10%
 * when the links are high-grade deformed. The review used to drop the floor to zero for a case that declared
 * high-grade links, which took that case below the clause: at fy 420 the floor is 0.0010 b and 0.4/fy is 0.000952 b,
 * so the declared case was given about 5% less web steel than the code asks.
 *
 * Both branches are pinned on a 300 mm web. The beam page does not ask for the link steel type, so the declared branch
 * is not reachable from the UI today and this test is its only proof. A green device artifact can only show that the
 * reachable default branch did not move.
 */
class BeamShearMinimumFloorTest {
    private fun floor(declared: BeamShearCodeReview.CaseDeclarations): Double =
        BeamShearCodeReview.review(
            DesignCode.ECP, fcu = 30.0, fy = 420.0, width = 300.0, depth = 500.0, effectiveDepth = 450.0,
            demandKn = 126.75, diameterMm = 10.0, legs = 2, spacingMm = 200.0, declared = declared
        ).checks.first { it.name == "Web steel per unit length" }.limit

    private fun floorAt(fy: Double, declared: BeamShearCodeReview.CaseDeclarations): Double =
        BeamShearCodeReview.review(
            DesignCode.ECP, fcu = 30.0, fy = fy, width = 300.0, depth = 500.0, effectiveDepth = 450.0,
            demandKn = 126.75, diameterMm = 10.0, legs = 2, spacingMm = 200.0, declared = declared
        ).checks.first { it.name == "Web steel per unit length" }.limit

    @Test
    fun `declared high-grade links take the 0_10 per cent floor`() {
        assertEquals(0.30, floor(BeamShearCodeReview.CaseDeclarations(linkSteelIsHighGradeDeformed = true)), 1e-6)
    }

    @Test
    fun `undeclared or plain links keep the 0_15 per cent floor`() {
        assertEquals(0.45, floor(BeamShearCodeReview.CaseDeclarations()), 1e-6)
        assertEquals(0.45, floor(BeamShearCodeReview.CaseDeclarations(linkSteelIsHighGradeDeformed = false)), 1e-6)
    }

    @Test
    fun `the low-grade 0_4 over fy term still governs over the table floor`() {
        // fy 240: 0.4/240 = 0.001667, which is above both the 0.0010 and the 0.0015 table floors, so the
        // table is a floor and not the rule. 0.001667 x 300 = 0.500 mm2/mm either way.
        assertEquals(0.50, floorAt(fy = 240.0, BeamShearCodeReview.CaseDeclarations(linkSteelIsHighGradeDeformed = true)), 1e-6)
        assertEquals(0.50, floorAt(fy = 240.0, BeamShearCodeReview.CaseDeclarations()), 1e-6)
    }
}
