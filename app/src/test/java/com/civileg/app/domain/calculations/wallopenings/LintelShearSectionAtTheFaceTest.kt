// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.exposure.Exposure
import com.civileg.app.domain.calculations.exposure.SurfaceExposure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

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
    fun theEcpFaceDemandIsTheClauseArithmeticAndNotTheOffset() {
        // The page's own numbers: w = 50.0 kN/m entered as the factored linear load, Ln = 1000 mm = 1.0 m, h = 280 mm.
        // 4-2-4-1-1 item أ places the shear at the support face, so Qu = w * Ln / 2 = 50.0 * 1.0 / 2 = 25.00 kN.
        val r = ECPWallOpening().design(inputs(openingFromBase = 1520.0, openingHeight = 1200.0))
        val detail = r.lintel!!
        assertEquals("the face demand is w*Ln/2 = 25.00 kN", 25.00, detail.designShearKN, 1e-6)
        // The offset would take w * (Ln/2 - d/2) at the page's own d, a smaller demand on every span: on this section
        // Le = min(2500 c-to-c, 1000 + 241, 1.05 x 1000) = 1050 mm and Le/d = 4.36, so 50.0 * (1.0/2 - 0.241/2) =
        // 18.98 kN. The expected offset is written from the page's d rather than a carried figure, so it moves with the
        // section: the assertion fails if the offset comes back, and the pin above fails if the demand is taken on a
        // different span.
        val atHalfD = 50.0 * (1.0 / 2.0 - detail.effectiveDepthMm / 2000.0)
        assertTrue(
            "the demand must not be the d/2 value " + "%.2f".format(atHalfD) + " kN: " + detail.designShearKN,
            abs(detail.designShearKN - atHalfD) > 0.5
        )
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
