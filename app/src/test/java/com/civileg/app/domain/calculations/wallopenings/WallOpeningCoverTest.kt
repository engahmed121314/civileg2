// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.exposure.EnvironmentSeverity
import com.civileg.app.domain.calculations.exposure.Exposure
import com.civileg.app.domain.calculations.exposure.SurfaceExposure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cover check on the wall opening page, on the ACI and SBC lanes.
 *
 * The page takes the cover as an input. The minimum it is checked against is the printed row of SBC 304 /
 * ACI 318 Table 20.6.1.3.1 for the surface the engineer entered, and for a wall that is the row the table prints
 * as "Slabs, joists, and walls" - 20 mm for Dia 36 and smaller, not the beam and column row's 40 mm. A cover below
 * it is a FAIL, not a warning: a warning on a sheet reads as advice, and a 15 mm cover on a wall is a detail that
 * does not meet the code.
 */
class WallOpeningCoverTest {

    private fun inputs(
        coverMm: Double,
        exposure: Exposure?,
        wallThicknessMm: Double = 200.0,
        openingWidthMm: Double = 4000.0
    ) = WallOpeningDesign.Inputs(
        wallHeightMm = 4000.0,
        wallThicknessMm = wallThicknessMm,
        openingWidthMm = openingWidthMm,
        openingHeightMm = 1500.0,
        openingFromBaseMm = 1600.0,
        wallLengthMm = 6000.0,
        fcu = 25.0,
        fy = 400.0,
        loadAboveOpeningKNm = 80.0,
        loadBasisConfirmed = true,
        openingOffsetFromLeftMm = null,
        coverMm = coverMm,
        exposure = exposure
    )

    private val interior = Exposure(SurfaceExposure.INTERIOR)

    @Test
    fun aCoverBelowTheWallRowFailsAndNamesTheMinimumTheTableAndTheRow() {
        listOf("ACI" to ACIWallOpening(), "SBC" to SBCWallOpening()).forEach { (code, engine) ->
            val res = engine.design(inputs(coverMm = 15.0, exposure = interior))
            assertEquals("$code: 15 mm on an interior wall is below the 20 mm the table prints",
                WallOpeningDesign.Status.FAIL, res.status)
            val warning = res.warningsEn.orEmpty().firstOrNull { it.contains("20 mm") }
            assertTrue("$code: no warning names the 20 mm minimum: ${res.warningsEn}", warning != null)
            assertTrue("$code: the warning names the table: $warning", warning!!.contains("Table 20.6.1.3.1"))
            assertTrue("$code: the warning names the row it read: $warning", warning.contains("walls"))
            assertTrue("$code: the warning states the entered cover: $warning", warning.contains("15"))
        }
    }

    @Test
    fun aCoverAtOrAboveTheMinimumPassesAndStatesTheMinimum() {
        listOf("ACI" to ACIWallOpening(), "SBC" to SBCWallOpening()).forEach { (code, engine) ->
            val res = engine.design(inputs(coverMm = 25.0, exposure = interior))
            assertEquals("$code: 25 mm on an interior wall meets the 20 mm row",
                WallOpeningDesign.Status.PASS, res.status)
            assertTrue("$code: the sheet states the minimum it was checked against: ${res.codeNotes}",
                res.codeNotes.any { it.contains("20 mm") && it.contains("Table 20.6.1.3.1") })
        }
    }

    @Test
    fun castAgainstGroundRefusesACoverTheInteriorRowWouldAllow() {
        val res = ACIWallOpening().design(
            inputs(coverMm = 25.0, exposure = Exposure(SurfaceExposure.CAST_AGAINST_GROUND))
        )
        assertEquals("cast against ground takes the 75 mm row, so 25 mm fails",
            WallOpeningDesign.Status.FAIL, res.status)
        val warning = res.warningsEn.orEmpty().firstOrNull { it.contains("75 mm") }
        assertTrue("no warning names the 75 mm minimum: ${res.warningsEn}", warning != null)
    }

    @Test
    fun noExposureRefusesTheCoverCheckWithItsReasonInsteadOfAssumingTheMildestRow() {
        val res = SBCWallOpening().design(inputs(coverMm = 25.0, exposure = null))
        assertEquals("a cover check that could not run does not leave a pass behind",
            WallOpeningDesign.Status.NOT_ASSESSED, res.status)
        val warning = res.warningsEn.orEmpty().firstOrNull { it.contains("exposure was not entered") }
        assertTrue("no warning says the exposure is missing: ${res.warningsEn}", warning != null)
        assertTrue("the warning names the table it would have read: $warning",
            warning!!.contains("Table 20.6.1.3.1"))
    }

    @Test
    fun aSeverityWithNoRowInTheTableRefusesRatherThanBorrowingOne() {
        val res = ACIWallOpening().design(
            inputs(coverMm = 60.0, exposure = Exposure(SurfaceExposure.INTERIOR, EnvironmentSeverity.SEVERE))
        )
        assertEquals("the table has no severity rows", WallOpeningDesign.Status.NOT_ASSESSED, res.status)
        assertTrue("the refusal names the axis it had no row on: ${res.warningsEn}",
            res.warningsEn.orEmpty().any { it.contains("severity") })
    }
}
