package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two-layer rule of 11.7.2.3 is held per lane and printed with its own wording.
 *
 * Case: wall 3000 mm, opening 1200 x 1200 starting 900 above the base, wall length 5000 mm, fc' 25 MPa, fy 420 MPa,
 * factored load 30 kN/m, load basis confirmed. The lintel is a deep beam, so both ratios are 9.9.3.1: 0.0025.
 *
 * At 250 mm the clause gives one layer carrying the whole required area: 0.0025 x 250 x 1000 = 625 mm2/m, and the old
 * step printed that number as "per face". At 251 mm two layers are required, one-half in each face: 314 mm2/m per face.
 */
class AciSbcWallOpeningLayerRuleTest {

    private fun inputs(thicknessMm: Double) = WallOpeningDesign.Inputs(
        wallHeightMm = 3000.0,
        wallThicknessMm = thicknessMm,
        openingWidthMm = 1200.0,
        openingHeightMm = 1200.0,
        openingFromBaseMm = 900.0,
        wallLengthMm = 5000.0,
        fcu = 25.0,
        fy = 420.0,
        loadAboveOpeningKNm = 30.0,
        loadBasisConfirmed = true
    )

    private fun sbc(thicknessMm: Double) = SBCWallOpening().design(inputs(thicknessMm)).calculationSteps
    private fun aci(thicknessMm: Double) = ACIWallOpening().design(inputs(thicknessMm)).calculationSteps

    private fun layerStep(steps: List<String>) = steps.first { it.startsWith("Wall reinforcement layers") }
    private fun meshStep(steps: List<String>) = steps.first { it.startsWith("Wall mesh") }

    @Test
    fun atTheThresholdTheOneLayerCarriesTheWholeArea() {
        val sbcMesh = meshStep(sbc(250.0))
        assertTrue(layerStep(sbc(250.0)), layerStep(sbc(250.0)).contains("one layer carrying the full required area"))
        assertTrue(sbcMesh, sbcMesh.contains("in the single layer"))
        assertTrue(sbcMesh, sbcMesh.contains("= 625 mm2/m"))
        assertTrue(sbcMesh, !sbcMesh.contains("per face"))
        assertTrue(layerStep(sbc(250.0)), layerStep(sbc(250.0)).contains("250 mm"))
    }

    @Test
    fun aboveTheThresholdEachFaceCarriesHalf() {
        val sbcMesh = meshStep(sbc(251.0))
        assertTrue(layerStep(sbc(251.0)), layerStep(sbc(251.0)).contains("two layers, half of the required area in each face"))
        assertTrue(sbcMesh, sbcMesh.contains("per face, 2 layers"))
        assertTrue(sbcMesh, sbcMesh.contains("= 314 mm2/m"))
    }

    @Test
    fun theAciLanePrintsItsThresholdAsQuotedNotVerified() {
        val step = layerStep(aci(251.0))
        assertTrue(step, step.contains("250 mm (as quoted, not verified)"))
        assertTrue(step, step.contains("11.7.2.3, ACI 318M-14"))
        assertTrue(step, step.contains("two layers"))
        assertTrue(layerStep(aci(250.0)), layerStep(aci(250.0)).contains("one layer"))
    }
}
