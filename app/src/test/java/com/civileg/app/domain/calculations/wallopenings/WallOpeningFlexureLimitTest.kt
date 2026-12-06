package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Table 4-1 gives Rmax for 240, 350, 400, 420, 500, 600 and 700 N/mm2. The wall-opening page used
 * to carry its own copy of that table with `else -> 0.176`, so a grade above 420 was handed the 500 row: fy 600
 * printed Rmax 0.176 against the table's 0.165 and allowed 6.7% more moment than the table gives, while citing
 * Table 4-1 beside the number. The page now reads the one shared table and refuses a grade it does not cover.
 */
class WallOpeningFlexureLimitTest {

    private fun inputs(fy: Double) = WallOpeningDesign.Inputs(
        wallHeightMm = 3000.0,
        wallThicknessMm = 200.0,
        openingWidthMm = 1800.0,
        openingHeightMm = 1200.0,
        openingFromBaseMm = 900.0,
        wallLengthMm = 6000.0,
        fcu = 25.0,
        fy = fy,
        loadAboveOpeningKNm = 50.0,
        loadBasisConfirmed = true
    )

    // Hand check of the mode: h = 3000 - 900 - 1200 = 900, clear span = 1800, piers = (6000-1800)/2 = 2100.
    // c/c = 1800 + 1050 + 1050 = 3900; d = 900 - 25 - 8 - 6 = 861 (first trial, stirrup 8, bar 12);
    // Le = min(3900, 1800 + 861, 1.05 x 1800) = min(3900, 2661, 1890) = 1890 mm; Le/d = 2.19 -> BEAM (1.25 < Le/d <= 4).
    @Test fun `fy 600 prints the table's Rmax, not the 500 row`() {
        val res = ECPWallOpening().design(inputs(600.0))
        assertEquals("BEAM", res.lintel?.mode)
        val flexure = res.calculationSteps.firstOrNull { it.contains("Rmax") }
            ?: error("the page printed no flexural limit row: ${res.calculationSteps}")
        assertTrue(flexure, flexure.contains("Rmax = 0.165"))
        assertFalse(flexure, flexure.contains("0.176"))
        assertTrue("the row must still cite the table it reads", flexure.contains("Table 4-1"))
    }

    @Test fun `fy 700 prints the table's 0_155`() {
        val res = ECPWallOpening().design(inputs(700.0))
        val flexure = res.calculationSteps.firstOrNull { it.contains("Rmax") }
            ?: error("the page printed no flexural limit row: ${res.calculationSteps}")
        assertTrue(flexure, flexure.contains("Rmax = 0.155"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a grade above the last table row is refused, not given a lower grade's row`() {
        ECPWallOpening().design(inputs(800.0))
    }
}
