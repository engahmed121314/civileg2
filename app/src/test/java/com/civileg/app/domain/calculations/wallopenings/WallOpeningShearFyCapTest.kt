package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 4-2-2-1-6-1 item (هـ): the yield stress of the shear reinforcement is taken as not more
 * than 420 N/mm². Above that grade the design credits no more than 420, so the stirrup spacing the page prints cannot
 * improve when fy goes up.
 *
 * The assertions are contracts, not pinned outputs: the same opening is designed at 420 and at 500 and the spacing has
 * to come out the same. The sweep also requires at least one case where the shear term governs (a spacing below the
 * 200 mm cap), because a case where the minimum ratio governs would satisfy the equality whatever the engine did.
 *
 * The minimum ratio stays on the entered fy - the clause states it as 0.4/fy, and a lower fy there can only add
 * steel - so this case is only about the ratio the shear demand is divided by.
 */
class WallOpeningShearFyCapTest {

    private val base = WallOpeningDesign.Inputs(
        wallHeightMm = 3000.0,
        wallThicknessMm = 200.0,
        openingWidthMm = 1000.0,
        openingHeightMm = 1200.0,
        openingFromBaseMm = 900.0,
        wallLengthMm = 4000.0,
        fcu = 25.0,
        fy = 420.0,
        loadAboveOpeningKNm = 50.0,
        loadBasisConfirmed = true
    )

    private fun spacing(load: Double, fy: Double): Double =
        ECPWallOpening().design(base.copy(loadAboveOpeningKNm = load, fy = fy)).lintel!!.stirrupSpacingMm

    @Test
    fun aGradeAboveTheLimitIsCreditedAtTheLimit() {
        var shearGoverned = 0
        for (load in listOf(100.0, 200.0, 300.0, 400.0, 600.0)) {
            val atCap = spacing(load, 420.0)
            val above = spacing(load, 500.0)
            assertEquals(
                "load $load kN: the cap cannot change whether the lintel is designed at all, so a zero spacing on one " +
                    "grade and a real one on the other is the defect showing through",
                atCap > 0.0, above > 0.0
            )
            if (atCap <= 0.0) continue
            assertEquals("load $load kN: 500 MPa has to be credited as 420 in the stirrup ratio", atCap, above, 1e-9)
            if (atCap < 200.0) shearGoverned++
        }
        assertTrue(
            "no case in the sweep let the shear term govern - every spacing came out at the 200 mm cap - so the " +
                "equality above proves nothing and this case has to be given a heavier opening",
            shearGoverned > 0
        )
    }
}
