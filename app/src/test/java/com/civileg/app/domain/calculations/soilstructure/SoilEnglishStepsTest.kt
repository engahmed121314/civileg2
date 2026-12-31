package com.civileg.app.domain.calculations.soilstructure

import com.civileg.app.domain.calculations.EnglishExportGuard
import com.civileg.app.domain.calculations.base.SoilStructureInteraction
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An English export must not receive Arabic text.
 *
 * The soil page handed the English PDF reporter `calculationSteps`, which are Arabic, so an English report for this
 * page printed Arabic calculation steps. The fix gives the result an English twin and hands the reporter
 * `calculationStepsEn.ifEmpty { calculationSteps }`, the shape the wall-opening page already uses.
 *
 * This test is the guard rather than the proof of the fix: it takes the exact expression the view model passes, for
 * every code the page serves, and fails if the list it produces holds an Arabic character. A page that later forgets
 * its English twin fails here instead of printing Arabic on an English sheet.
 */
class SoilEnglishStepsTest {

    private fun defaults() = SoilStructureInteraction.Inputs(
        foundationLengthMm = 3000.0,
        foundationWidthMm = 2000.0,
        foundationThicknessMm = 500.0,
        columnLoadKN = 1200.0,
        momentKNm = 50.0,
        soilBearingCapacityKpa = 150.0,
        soilUnitWeightKnm3 = 18.0,
        frictionAngleDeg = 30.0,
        fcu = 25.0,
        fy = 360.0,
        embedmentDepthMm = 1500.0,
        horizontalForceKN = 60.0,
        columnWidthMm = 500.0,
        columnDepthMm = 500.0
    )

    @Test
    fun everyCodeHandsTheEnglishReporterAListWithNoArabicInIt() {
        val engines = listOf(
            "ECP" to ECPSoilStructure(),
            "ACI" to ACISOilStructure(),
            "SBC" to SBCSoilStructure()
        )
        for ((code, engine) in engines) {
            val res = engine.design(defaults())

            // Exactly the expression SoilStructureViewModel passes to the English PDF reporter.
            val forTheEnglishSheet = res.calculationStepsEn.ifEmpty { res.calculationSteps }
            assertTrue("$code: the English report would receive no steps at all", forTheEnglishSheet.isNotEmpty())

            EnglishExportGuard.assertEnglish("soil structure ($code)", forTheEnglishSheet)
        }
    }

    @Test
    fun theEnglishTwinCarriesTheSameNumberOfRowsAsTheArabicOne() {
        val res = ECPSoilStructure().design(defaults())
        assertTrue("the engine writes steps", res.calculationSteps.isNotEmpty())
        assertTrue(
            "Arabic ${res.calculationSteps.size} rows against English ${res.calculationStepsEn.size}: a row added to " +
                "one side and not the other is how the Arabic sheet and the English sheet start saying different things",
            res.calculationSteps.size == res.calculationStepsEn.size
        )
    }
}
