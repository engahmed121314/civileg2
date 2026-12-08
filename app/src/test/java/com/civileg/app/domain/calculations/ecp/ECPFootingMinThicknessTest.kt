package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-7-1-5: the thickness of an isolated footing is not less than 300 mm AND not less
 * than the smaller column dimension, and must satisfy the shear and punching clauses.
 *
 * The engine applies the rule (ECPFooting -> ECP2025FootingRules.sizedThickness). What was missing is the page saying
 * which of the two bounds set the thickness: without it a 300 reads as a chosen value rather than a floor, and a footing
 * under a 400 mm column has no row at all that mentions the column bound.
 */
class ECPFootingMinThicknessTest {

    private fun design(colMm: Double, requestedMm: Double) = ECPFooting().designIsolatedFooting(
        fcu = 25.0, fy = 360.0, columnWidth = colMm, columnDepth = colMm,
        axialLoad = 1200.0, momentX = 0.0, momentY = 0.0,
        soilBearingCapacity = 200.0, footingDepth = requestedMm,
        loadCombination = LoadCombination.DEAD_LIVE, serviceAxialLoad = 800.0
    )

    @Test fun aColumnBiggerThanTheFloorSetsTheThickness() {
        // 400 mm column, 300 mm requested: the 300 is the floor and not the answer, so the placed thickness is 400 and
        // the engine says which bound raised it.
        val r = design(400.0, 300.0)
        assertEquals(400.0, r.requiredThickness, 1e-9)
        assertTrue(
            "the report must name the column bound, not just a number",
            r.warnings.any { it.contains("6-7-1") && it.contains("smaller column dimension") }
        )
    }

    @Test fun theFloorStillGovernsASmallColumn() {
        // 250 mm column: the floor governs and nothing is raised, so the warning must not appear.
        val r = design(250.0, 300.0)
        assertEquals(300.0, r.requiredThickness, 1e-9)
        assertTrue(r.warnings.none { it.contains("Thickness raised") })
    }

    @Test fun thePageRowNamesTheBoundThatGoverned() {
        val engine = testCalculatorEngine()
        fun row(colMm: Double) = engine.calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, ps = 800.0,
            fcu = 25.0, fy = 360.0, soil = 200.0, colB = colMm, colT = colMm, code = DesignCode.ECP
        ).safetyChecks.first { it.name.startsWith("Minimum Thickness") }

        val big = row(400.0)
        assertEquals("Minimum Thickness - smaller column dimension", big.name)
        assertEquals(400.0, big.limit, 1e-9)
        assertTrue(big.isSafe)

        val small = row(250.0)
        assertEquals("Minimum Thickness - 300 mm floor", small.name)
        assertEquals(300.0, small.limit, 1e-9)
        assertTrue(small.isSafe)

        // The row ran, so the report's Reason cell prints what it compared and which bound set the number, instead of a
        // dash under a PASS. No page number is printed: the page lives in the commit, not in a string.
        assertTrue(big.basis.orEmpty(), big.basis.orEmpty().contains("smaller column dimension"))
        assertTrue(big.basis.orEmpty(), big.basis.orEmpty().contains("against the 400 mm"))
        assertTrue(small.basis.orEmpty(), small.basis.orEmpty().contains("300 mm floor"))
        assertTrue(big.basis.orEmpty(), !big.basis.orEmpty().contains("6-69"))
    }
}
