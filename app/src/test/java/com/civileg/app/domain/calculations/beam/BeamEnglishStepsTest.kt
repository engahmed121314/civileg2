package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.EnglishExportGuard
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam page, on the English export guard.
 *
 * BeamViewModel hands the English PDF reporter `calculationSteps = res.calculationSteps` (BeamViewModel.kt:630), and
 * the reporter prints each step's title and the rows CalculationStepRows builds, verbatim. This test runs the engine
 * the page runs, for every code the page offers, and hands the same list to the guard.
 *
 * The guard renders through CalculationStepRows, the function the reporter calls, so a green here is a statement
 * about the sheet: if the engine writes Arabic into a step, this fails and names the rows.
 */
class BeamEnglishStepsTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(code: DesignCode) = engine.designBeam(
        width = 300.0, height = 600.0, span = 5.0, fcu = 25.0, fy = 400.0,
        deadLoad = 15.0, liveLoad = 10.0, preferredDiameter = 16, code = code
    )

    @Test
    fun everyCodeHandsTheEnglishReporterStepsWithNoArabicInThem() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val res = design(code)
            assertTrue("$code: the engine writes steps", res.calculationSteps.isNotEmpty())
            // Exactly the expression BeamViewModel passes to the English report.
            EnglishExportGuard.assertEnglishSteps("beam ($code)", res.calculationSteps)
        }
    }
}
