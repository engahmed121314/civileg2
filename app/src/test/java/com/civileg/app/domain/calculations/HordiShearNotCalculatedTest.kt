package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.ecp.ECPHordiSlabDesign
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Outside the concrete-only exception of ECP 203-2025 §4-2-2-1-6-د-2 the engine computes no shear capacity, so
 * there is no shear check to pass or fail. The result is incomplete on shear, never failed on it.
 *
 * Section: fcu 30, fy 420, bw 100, rib spacing 500, h 300 with a 60 topping, so the exception's ceiling
 * max(250, 2.5 x 60, 100/2) = 250 mm is exceeded and the rib is ineligible. Span 4000, Mu 5 kN.m, Vu 5 kN,
 * so nothing else in the section is near a limit.
 */
class HordiShearNotCalculatedTest {

    private fun ecp(h: Double = 300.0) = ECPHordiSlabDesign().designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 100.0, ribSpacing = 500.0,
        totalThickness = h, toppingThickness = 60.0, span = 4000.0,
        designMoment = 5.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 12.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS)

    @Test
    fun `a rib outside the concrete-only exception reports no failed shear check`() {
        val res = ecp()
        assertFalse(res.isSafe)
        assertFalse("Shear was not computed, so it cannot be a failed check: ${res.failedCheckReasons}", res.assessedFailure == true)
        assertTrue(res.failedCheckReasons.orEmpty().none { it.contains("shear", ignoreCase = true) })
        assertTrue(res.warnings.any { it.contains("4-2-2-1-6") })
    }

    @Test
    fun `a rib inside the exception is unchanged`() {
        val res = ecp(h = 250.0)
        assertFalse("Shear was computed here and 5 kN is under the capacity: ${res.failedCheckReasons}",
            res.failedCheckReasons.orEmpty().any { it.contains("shear", ignoreCase = true) })
    }
}
