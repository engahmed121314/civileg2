// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Lintel stirrups over a wall opening are credited at no more than 420 MPa.
 *
 * SBC 304 22.5.3.3 sends the fy and fyt used to calculate Vs to the limits in 20.2.2.4, and
 * Table 20.2.2.4a gives 420 for a deformed bar under Shear. So the minimum Av/s the table asks for has
 * to be computed at 420 whatever grade is entered, and the spacing it allows must never come out wider than that.
 *
 * The geometry is chosen so the minimum-steel term governs the spacing rather than the d/2 cap, at both 420 and 500:
 * a 400 mm wall, opening 4000 x 1500 at 1650 from the base, so h = 850, d = 809, d/2 = 404.5 mm, and the minimum
 * Av/s allows about 302 mm at 420 against 359 mm at 500. A d/2-capped case would hide the difference, which is why
 * the depth matters here.
 */
class AciSbcWallOpeningFyCapTest {

    private fun inputs(fy: Double) = WallOpeningDesign.Inputs(
        wallHeightMm = 4000.0,
        wallThicknessMm = 400.0,
        openingWidthMm = 4000.0,
        openingHeightMm = 1500.0,
        openingFromBaseMm = 1650.0,
        wallLengthMm = 6000.0,
        fcu = 25.0,
        fy = fy,
        loadAboveOpeningKNm = 80.0,
        loadBasisConfirmed = true,
        openingOffsetFromLeftMm = null,
        coverMm = 25.0,
        exposure = com.civileg.app.domain.calculations.exposure.Exposure(
            com.civileg.app.domain.calculations.exposure.SurfaceExposure.INTERIOR
        )
    )

    @Test
    fun aciAndSbcLintelStirrups_doNotCreditYieldAbove420() {
        for (engine in listOf(ACIWallOpening(), SBCWallOpening())) {
            val r = engine.design(inputs(500.0))
            val detail = requireNotNull(r.lintel) { "${engine.javaClass.simpleName}: no lintel detail" }

            assertEquals("BEAM", detail.mode)
            assertTrue("the case must design stirrups", detail.stirrupSpacingMm > 0.0)

            // The spacing must not exceed what Av,min/s allows with the yield the table permits: the greater of
            // 0.062 sqrt(f'c) b / fyt and 0.35 b / fyt at fyt = 420, and never more than d/2 or 600 mm.
            val fyt = minOf(500.0, 420.0)
            val avMinPerMm = max(0.062 * sqrt(25.0) * 400.0 / fyt, 0.35 * 400.0 / fyt)
            val stirrupArea = detail.stirrupLegs * PI * detail.stirrupDiaMm * detail.stirrupDiaMm / 4.0
            val allowed = min(stirrupArea / avMinPerMm, min(detail.effectiveDepthMm / 2.0, 600.0))

            assertTrue(
                "${engine.javaClass.simpleName}: spacing ${detail.stirrupSpacingMm} mm exceeds the ${allowed} mm the " +
                    "minimum-steel row allows at fyt = $fyt MPa",
                detail.stirrupSpacingMm <= allowed + 1e-6
            )
        }
    }
}
