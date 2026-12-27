// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.exposure.Exposure
import com.civileg.app.domain.calculations.exposure.SurfaceExposure
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shear step cites the equation that produced the number beside it.
 *
 * A deep lintel does not use the ordinary-beam numbers unchanged: it multiplies qu,max by delta_d (ECP 203 Eq 4-56-b) and
 * takes its stirrup minimum from the deep-beam clause (4-2-5-2-4 item k) instead of the ordinary minimum (Eq 4-40). The step
 * lines named only Eq 4-24 and 4-27, and only Eq 4-33/4-34 with Eq 4-40 - citations that do not cover the figures they
 * sit beside, on a page whose whole claim is that a number and its clause travel together.
 */
class EcpWallOpeningDeepCitationTest {

    private fun inputs(openingFromBase: Double) = WallOpeningDesign.Inputs(
        wallHeightMm = 3000.0,
        wallThicknessMm = 200.0,
        openingWidthMm = 1000.0,
        openingHeightMm = 1200.0,
        openingFromBaseMm = openingFromBase,
        wallLengthMm = 4000.0,
        fcu = 25.0,
        fy = 360.0,
        loadAboveOpeningKNm = 50.0,
        loadBasisConfirmed = true,
        exposure = Exposure(SurfaceExposure.INTERIOR),
        ecpDurabilityRow = com.civileg.app.domain.calculations.exposure.EcpDurabilityRow.CARBONATION_DRY
    )

    private fun stepsEn(r: WallOpeningDesign.Result) = r.calculationStepsEn.joinToString(" | ")

    @Test
    fun aDeepLintelCitesTheDeepBeamEquationsBesideItsNumbers() {
        // h = 3000 - 500 - 1200 = 1300 mm, so the lintel is deep against a 1000 mm opening.
        val r = ECPWallOpening().design(inputs(openingFromBase = 500.0))
        val text = stepsEn(r)
        assertTrue("the shear line must carry the delta_d factor it used: $text", text.contains("Eq. 4-24, 4-27 x Eq. 4-56-b"))
        assertTrue("the stirrup minimum must name the deep-beam clause: $text", text.contains("minimum 4-2-5-2-4 item k"))
        assertFalse("and not the ordinary minimum: $text", text.contains("minimum Eq. 4-40"))
    }

    @Test
    fun anOrdinaryLintelKeepsTheOrdinaryCitations() {
        // The engine has three bands on ratio = le/d: <= 1.25 is the deep beam, 1.25 to 4.0 returns STRUT_AND_TIE with no
        // design at all, and above 4.0 is the ordinary beam branch this case needs. With a 1000 mm clear opening le is
        // capped at 1.05 x 1000 = 1050 mm, so the ordinary branch needs d below 262.5 mm: h = 3000 - 1520 - 1200 = 280 mm
        // gives d = 280 - 25 - 8 - 6 = 241 mm and ratio = 1050/241 = 4.36. A 500 mm lintel, which is what this case first
        // used, lands at ratio 2.28 in the strut-and-tie band, where the page emits no shear step at all.
        val r = ECPWallOpening().design(inputs(openingFromBase = 1520.0))
        val text = stepsEn(r)
        assertTrue("the ordinary shear line: $text", text.contains("Eq. 4-24, 4-27)"))
        assertTrue("the ordinary minimum: $text", text.contains("minimum Eq. 4-40"))
        assertFalse("no deep-beam clause on this path: $text", text.contains("4-56"))
    }
}
