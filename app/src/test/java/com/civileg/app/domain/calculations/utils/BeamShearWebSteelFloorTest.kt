package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The minimum web steel floor is graded, and the grade is the one the print names.
 *
 * ECP 4-2-2-1-6 item أ gives mu,min = 0.4/fy (Eq 4-40) and not less than 0.15% of the section for mild steel, 0.10%
 * for high-strength ribbed steel. The print draws that line at fy 240 in its own parenthetical, so a 240 grade takes
 * 0.0015 and every grade above it takes 0.0010 - which only bites where 0.4/fy falls under the floor, that is at fy 400
 * and above.
 *
 * Hand numbers, width 300 mm:
 *   fy 420: 0.4/420 = 0.0009524, floor 0.0010 -> 0.0010 x 300 = 0.30 mm2/mm
 *   fy 360: 0.4/360 = 0.0011111, above the floor -> 0.0011111 x 300 = 0.3333 mm2/mm
 *   fy 240: 0.4/240 = 0.0016667, above the 0.0015 floor -> 0.0016667 x 300 = 0.50 mm2/mm
 */
class BeamShearWebSteelFloorTest {

    private fun webSteelLimit(fy: Double): Double {
        val review = BeamShearCodeReview.review(
            code = DesignCode.ECP,
            fcu = 30.0,
            fy = fy,
            width = 300.0,
            depth = 600.0,
            effectiveDepth = 550.0,
            demandKn = 100.0,
            diameterMm = 8.0,
            legs = 2,
            spacingMm = 200.0
        )
        return review.checks.single { it.name == "Web steel per unit length" }.limit
    }

    @Test
    fun `a 420 grade takes the high-strength floor of 0_10 per cent`() {
        assertEquals(0.30, webSteelLimit(420.0), 1e-9)
    }

    @Test
    fun `a 360 grade is governed by 0_4 over fy, not by either floor`() {
        assertEquals(0.4 / 360.0 * 300.0, webSteelLimit(360.0), 1e-9)
    }

    @Test
    fun `a 240 grade is mild steel and is governed by 0_4 over fy above the 0_15 floor`() {
        assertEquals(0.4 / 240.0 * 300.0, webSteelLimit(240.0), 1e-9)
    }
}
