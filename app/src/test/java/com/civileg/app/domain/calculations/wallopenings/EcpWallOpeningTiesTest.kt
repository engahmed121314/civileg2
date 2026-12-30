package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Closed ties on the ECP wall page, clause 6-2-5-2-2.
 *
 * The clause that gives the horizontal percentage continues: when the vertical steel exceeds 1 % of the section, or
 * the wall is wholly in compression, closed ties are added to the horizontal reinforcement, not less than 6 mm or
 * 0.25 of the vertical bar diameter whichever is larger, tying vertical and horizontal on both faces through the
 * wall thickness, at not less than four points per square metre. The page designed the mesh and stopped there, so a
 * wall in compression came out with vertical and horizontal bars and no ties, and nothing on the sheet said a tie
 * was owed.
 *
 * The fixture is the one the cover test uses: 4000 high, 200 thick, opening 4000 x 1500 at 1600, so the wall is
 * ordinary and the lintel designs. Only the stress state changes between the two cases, because that is the input
 * the clause keys on here: no row of Table 6-14 reaches 1 % of the section, so the ratio arm cannot fire from this
 * engine's own minimums and the state is what decides.
 */
class EcpWallOpeningTiesTest {

    private fun inputs(state: WallOpeningDesign.WallStressState) = WallOpeningDesign.Inputs(
        wallHeightMm = 4000.0,
        wallThicknessMm = 200.0,
        openingWidthMm = 4000.0,
        openingHeightMm = 1500.0,
        openingFromBaseMm = 1600.0,
        wallLengthMm = 6000.0,
        fcu = 25.0,
        fy = 400.0,
        loadAboveOpeningKNm = 80.0,
        loadBasisConfirmed = true,
        openingOffsetFromLeftMm = null,
        coverMm = 25.0,
        stressState = state
    )

    @Test
    fun aWallWhollyInCompressionIsToldItOwesClosedTies() {
        val r = ECPWallOpening().design(inputs(WallOpeningDesign.WallStressState.WHOLLY_IN_COMPRESSION))
        val row = r.calculationSteps.firstOrNull { it.contains("كانات حيوية مغلقة") }
        assertTrue("the sheet must print the tie row: ${r.calculationSteps}", row != null)
        requireNotNull(row)
        assertTrue("the row names the clause: $row", row.contains("6-2-5-2-2"))
        assertTrue("the row gives the diameter: $row", row.contains("Φ6"))
        assertTrue("the row gives the grid: $row", row.contains("500"))
        assertTrue("the row says why: $row", row.contains("الحائط كله في ضغط"))
        assertFalse("a required tie is not printed as not required: $row", row.contains("غير مطلوبة"))

        val en = r.calculationStepsEn.firstOrNull { it.contains("Closed ties") }
        assertTrue("the English sheet prints it too: ${r.calculationStepsEn}", en != null)
        requireNotNull(en)
        assertTrue("the English row names the clause: $en", en.contains("6-2-5-2-2"))
        assertTrue("the English row gives the diameter: $en", en.contains("Ø6"))
    }

    @Test
    fun aWallInBendingWithLessThanOnePercentIsToldItDoesNot() {
        val r = ECPWallOpening().design(inputs(WallOpeningDesign.WallStressState.BENDING))
        val row = r.calculationSteps.firstOrNull { it.contains("كانات حيوية مغلقة") }
        assertTrue("the sheet still states the check it made: ${r.calculationSteps}", row != null)
        requireNotNull(row)
        assertTrue("the row says not required: $row", row.contains("غير مطلوبة"))
        assertFalse("and does not ask for a tie it is not owed: $row", row.contains("Φ6"))
    }
}
