package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP lintel steps must be reproducible from what they print. Each test pins one of the three steps whose printed
 * formula did not produce the printed number.
 *
 * Hand case: wall 4000 mm, thickness 250 mm, opening 600 x 1000 starting 1000 above the base, wall length 5000 mm,
 * fcu 25 MPa, fy 420 MPa, factored load 30 kN/m, cover 25 mm, load basis confirmed.
 *
 *   Le = min(2800, 600 + 1961 = 2561, 1.05 x 600 = 630) = 630 mm; Le/d = 0.32, a deep lintel.
 *   Mu = 30 x 0.63^2 / 8 = 1.4884 kN.m.
 *   ya = min(0.86 x 630, 0.87 x 1961) = 541.8 mm; As,req = 1,488,375 / ((420/1.15) x 541.8) = 7.52 mm2.
 *   As,min = 0.225 sqrt(25)/420 x 250 x 1961 = 1313 mm2, and the rule lets it be no more than 1.3 x 7.52 = 9.78 mm2,
 *   so the design uses 9.78 mm2, which is the number the step used to print under the flexural formula.
 *   Qu = 30 x 0.35 x 0.6 = 6.30 kN; qu = 6300 / (250 x min(1961, 600)) = 0.042 MPa.
 *   qu,max = 0.70 sqrt(25/1.5) = 2.857 MPa x (7/8 + 0.5/(600/1961) = 2.509) = 7.17 MPa.
 */
class EcpWallOpeningStepsTest {

    private fun design() = ECPWallOpening().design(
        WallOpeningDesign.Inputs(
            wallHeightMm = 4000.0,
            wallThicknessMm = 250.0,
            openingWidthMm = 600.0,
            openingHeightMm = 1000.0,
            openingFromBaseMm = 1000.0,
            wallLengthMm = 5000.0,
            fcu = 25.0,
            fy = 420.0,
            loadAboveOpeningKNm = 30.0,
            loadBasisConfirmed = true
        )
    )

    @Test
    fun shearStepPrintsTheWidthItDividedBy() {
        val step = design().calculationSteps.first { it.contains("qu = Qu/(b") }
        // The engine divides by b x min(d, Ln) on a deep lintel; the step has to name that width, not d.
        assertTrue(step, step.contains("g = min(d, Ln) = 600"))
        assertTrue(step, step.contains("0.042"))
        // 6300 / (250 x 1961) = 0.013 is the number the old printed formula would give.
        assertTrue(step, !step.contains("0.013"))
    }

    @Test
    fun theFlexuralAreaIsPrintedApartFromTheMinimumRule() {
        val steps = design().calculationSteps
        val flexural = steps.first { it.contains("As,req") }
        assertTrue(flexural, flexural.contains("7.5"))
        val minimum = steps.first { it.contains("Eq.4-9") && it.contains("As,min") }
        assertTrue(minimum, minimum.contains("9.8"))
        assertTrue(minimum, minimum.contains("1.3"))
    }

    @Test
    fun shearLimitNamesTheDepthFactorThatProducedIt() {
        val step = design().calculationSteps.first { it.contains("qu,max") }
        assertTrue(step, step.contains("Eq.4-56-b"))
        assertTrue(step, step.contains("2.509"))
        assertTrue(step, step.contains("7.17"))
    }

    // The ratio on the mesh line is printed at the precision it is used, so the spacing beside it follows from the
    // printed figure: 0.45% of 250 x 1000 / 2 = 563 mm2/m per face, and D10 at 78.54 x 1000 / 563 = 139.5 floored to
    // 135 mm. The old line printed 0.4%, which gives 500 mm2/m and D10@155.
    @Test
    fun meshStepPrintsTheRatioItUsed() {
        val step = design().calculationSteps.first { it.contains("6-14") && it.contains("10") }
        assertTrue(step, step.contains("0.45%"))
        assertTrue(step, step.contains("563"))
        assertTrue(step, step.contains("135"))
        assertTrue(step, !step.contains("0.4%"))
    }
}
