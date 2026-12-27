package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.exposure.Exposure
import com.civileg.app.domain.calculations.exposure.SurfaceExposure
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shear section of a lintel is at the support face, on all three lanes.
 *
 * ECP 203 4-2-4-1-1: the shear force is generally the one at the support faces, and d/2 from the inner face
 * is permitted only for the indirect-support case of item أ or for a concentrated load within 2d under item ب. SBC 304
 * 9.4.3.1 and 9.4.3.2: the face for a beam built integrally with its supports, and d from the face only where
 * 9.4.3.2 (a) to (c) all hold. This page collects no support type, so neither reduction can be established, and the demand
 * is the one at the face.
 *
 * The ECP lane used to take d/2 and the ACI and SBC lane used to take d, both unconditionally, which under-stated the
 * demand on every lintel either designed.
 */
class LintelShearSectionAtTheFaceTest {

    private fun inputs(openingFromBase: Double, openingHeight: Double) = WallOpeningDesign.Inputs(
        wallHeightMm = 3000.0,
        wallThicknessMm = 200.0,
        openingWidthMm = 1000.0,
        openingHeightMm = openingHeight,
        openingFromBaseMm = openingFromBase,
        wallLengthMm = 4000.0,
        fcu = 25.0,
        fy = 360.0,
        loadAboveOpeningKNm = 50.0,
        loadBasisConfirmed = true,
        exposure = Exposure(SurfaceExposure.INTERIOR),
        ecpDurabilityRow = com.civileg.app.domain.calculations.exposure.EcpDurabilityRow.CARBONATION_DRY
    )

    @Test
    fun theEcpLintelTakesItsShearAtTheFace() {
        // h = 3000 - 1520 - 1200 = 280 over a 1000 mm opening: d = 241 and le/d = 4.36, the ordinary branch.
        val r = ECPWallOpening().design(inputs(openingFromBase = 1520.0, openingHeight = 1200.0))
        val steps = r.calculationStepsEn.joinToString(" | ")
        assertTrue("the section must be named as the face: $steps", steps.contains("Shear section at the support face"))
        assertTrue("and the d/2 permission refused: $steps", steps.contains("d/2 reduction is not taken"))
        assertTrue("no d/2 offset may be subtracted: $steps", !steps.contains("d/2 from the face"))
    }

    @Test
    fun theAciLintelTakesItsShearAtTheFace() {
        // h = 3000 - 1600 - 1200 = 200 mm over a 1000 mm opening: Ln = 1000 > 4h = 800, so the ordinary branch,
        // which is the only branch that writes a shear step. The earlier input (from base 1300, h = 500) landed in the
        // deep-beam branch, where a lintel goes to strut-and-tie and no shear step exists to name the section.
        val r = ACIWallOpening().design(inputs(openingFromBase = 1600.0, openingHeight = 1200.0))
        val steps = r.calculationStepsEn.joinToString(" | ")
        assertTrue("the section must be named as the face: $steps", steps.contains("Shear at the support face"))
        assertTrue("the 9.4.3.2 permission must be refused: $steps", steps.contains("9.4.3.2 d-section is not taken"))
        assertTrue("no d offset may be printed: $steps", !steps.contains("Shear at d from face"))
    }

    @Test
    fun theSbcLintelTakesItsShearAtTheFace() {
        // The same ordinary-branch input as the ACI case: Ln = 1000 > 4h = 800.
        val r = SBCWallOpening().design(inputs(openingFromBase = 1600.0, openingHeight = 1200.0))
        val steps = r.calculationStepsEn.joinToString(" | ")
        assertTrue("the section must be named as the face: $steps", steps.contains("Shear at the support face"))
        assertTrue("no d offset may be printed: $steps", !steps.contains("Shear at d from face"))
    }
}
