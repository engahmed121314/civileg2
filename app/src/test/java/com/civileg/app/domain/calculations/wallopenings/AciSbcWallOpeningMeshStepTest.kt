package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI/SBC wall-mesh step prints the ratio it used, at the precision it used it.
 *
 * Case: wall 3000 mm, thickness 250 mm, opening 1200 x 1200 starting 900 above the base, wall length 5000 mm, fc' 25 MPa,
 * fy 420 MPa, factored load 30 kN/m. The lintel is a deep beam, so the mesh ratios are 9.9.3.1: 0.0025 both ways. The
 * step used to print "0.3%", which is 0.0025 rounded to one decimal and does not reproduce the area beside it.
 */
class AciSbcWallOpeningMeshStepTest {

    private fun design() = SBCWallOpening().design(
        WallOpeningDesign.Inputs(
            wallHeightMm = 3000.0,
            wallThicknessMm = 250.0,
            openingWidthMm = 1200.0,
            openingHeightMm = 1200.0,
            openingFromBaseMm = 900.0,
            wallLengthMm = 5000.0,
            fcu = 25.0,
            fy = 420.0,
            loadAboveOpeningKNm = 30.0,
            loadBasisConfirmed = true
        )
    )

    @Test
    fun meshStepPrintsTheRatioAtThePrecisionItUses() {
        val step = design().calculationSteps.first { it.contains("Wall mesh") }
        assertTrue(step, step.contains("0.25%"))
        assertTrue(step, !step.contains("0.3% ="))
    }
}
