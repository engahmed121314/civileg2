// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.exposure.Exposure
import com.civileg.app.domain.calculations.exposure.SurfaceExposure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A lintel whose effective depth cannot be formed is refused, not clamped to zero.
 *
 * The page carried `effectiveDepthMm = max(d, 0.0)`, so a lintel too shallow for its cover and bars reported d = 0 mm
 * and that zero travelled into the detail as though it were a depth. d = h - cover - stirrup diameter - half the bar
 * diameter; when every trial comes out non-positive there is no depth to report, and the refusal has to say which
 * numbers made it one.
 */
class ECPWallOpeningEffectiveDepthTest {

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
    fun `a lintel too shallow for its cover and bars is refused and names the depth`() {
        // h = 3000 - 1500 - 1470 = 30 mm. The smallest set is a 8 mm stirrup and a 12 mm bar at 25 mm cover, so
        // d = 30 - 25 - 8 - 6 = -9 mm: no trial can have a positive depth.
        val r = ECPWallOpening().design(inputs(openingFromBase = 1500.0, openingHeight = 1470.0))

        assertEquals(WallOpeningDesign.Status.FAIL, r.status)
        val text = (r.warningsEn ?: r.warnings).joinToString(" | ")
        assertTrue("the refusal must name the effective depth: $text", text.contains("effective depth"))
        assertTrue("and give the number: $text", text.contains("= -9 mm"))
        assertTrue("and say it is not positive: $text", text.contains("not positive"))
        assertTrue("and say no design is reported: $text", text.contains("no lintel design is reported"))

        val detail = r.lintel
        assertTrue("the detail must be there even when refused", detail != null)
        assertTrue(
            "the detail must not report a clamped zero: ${detail!!.effectiveDepthMm}",
            detail.effectiveDepthMm < 0.0
        )
        assertEquals("no stirrups on a refused section", 0, detail.stirrupLegs)
    }

    @Test
    fun `a lintel that fits still designs and reports its depth`() {
        // The hand-calc wall from WallOpeningTest: h = 900, d = 900 - 25 - 8 - 12/2 = 861 mm on the first trial.
        val r = ECPWallOpening().design(inputs(openingFromBase = 900.0, openingHeight = 1200.0))
        assertFalse("this wall is not refused",
            (r.warningsEn ?: r.warnings).joinToString(" | ").contains("not positive"))
        assertEquals(861.0, r.lintel!!.effectiveDepthMm, 0.5)
        assertTrue("and it carries stirrups", r.lintel!!.stirrupLegs > 0)
    }
}
