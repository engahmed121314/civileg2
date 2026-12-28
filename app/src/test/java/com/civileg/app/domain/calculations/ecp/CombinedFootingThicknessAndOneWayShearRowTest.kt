package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The combined page's thickness is an input, and one-way shear is a listed check.
 *
 * Hand anchor: ECP golden geometry, factored P1 = 1500, P2 = 1800 kN, columns 400x500, c-c 4.0 m, SBC 200 kPa, fcu 25, fy 360.
 *   t = 600 (the default): d = 515 = 600 - 75 - 20/2 (the Dia 20 the design places at this thickness), L = 5750, B = 2300, q_ult = 249.53 kPa, w = 249.53*2.30 = 573.9 kN/m
 *     Vu at d/2 from the col-2 inner face (ECP 203-2025 6-7-3-2): x = 4.6932 - 0.25 - 0.2575 = 4.1857 m,
 *     V = 573.9*4.1857 - 1500 = 902.2 kN; Vc = 0.16*sqrt(25/1.5)*2300*515/1000 = 773.7 kN (Eq 4-29, printed) -> FAILS.
 *   t = 700: d = 616 = 700 - 75 - 18/2 (the Dia 18 the design places at this thickness), L = 5800, B = 2300,
 *     q_ult = 247.38, w = 568.97, x = 4.1607, Vu = 867.3 kN (only d/2 enters the section offset, so the millimetre
 *     moves it by 0.3 kN), Vc = 0.16*sqrt(25/1.5)*2300*616/1000 = 925.45 kN -> passes.
 *   The depth in each line is the one the design places at that thickness, not a fixed stand-in: a bar change moves
 *   the assumed d and with it Vc, so a change of bar size is an edit to this header, not a mystery 1 mm difference.
 * So the failing check the page used to hide behind an unsafe verdict is the one a 100 mm thickening answers.
 */
class CombinedFootingThicknessAndOneWayShearRowTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(combinedThickness: Double? = null) = engine.calculateFooting(
        CalculatorEngine.FootingType.COMBINED, 1500.0, 25.0, 360.0, 200.0, 400.0, 500.0, DesignCode.ECP,
        p2 = 1800.0, distance = 4000.0,
        // The page states the second column; 400 x 500 keeps this test on the geometry it was written for.
        col2B = 400.0, col2T = 500.0,
        combinedThickness = combinedThickness ?: 600.0,
        // The combined path refuses a design with no service load; the ECP averaged factor is 1.5.
        serviceLoad1Kn = 1500.0 / 1.5, serviceLoad2Kn = 1800.0 / 1.5
    , coverMm = 75.0)

    @Test fun defaultDepthIs600AndOneWayShearIsAListedFailingRow() {
        val r = design()
        assertEquals(600.0, r.thickness, 0.01)
        val row = r.safetyChecks.firstOrNull { it.name == "One-way Shear" }
        assertNotNull("the failing check must be listed, not only implied by an unsafe verdict", row)
        assertEquals(902.2, row!!.value, 1.0)
        assertEquals(773.7, row.limit, 1.0)
        assertFalse(row.isSafe)
        // A listed failing check is what the PDF header and the card read as UNSAFE.
        assertFalse(r.isSafe)
    }

    @Test fun theDepthInputReachesTheDesign() {
        val r = design(700.0)
        assertEquals(700.0, r.thickness, 0.01)
        assertEquals(5800.0, r.length, 1.0)
        assertEquals(2300.0, r.width, 1.0)
        val row = r.safetyChecks.firstOrNull { it.name == "One-way Shear" }
        assertNotNull(row)
        assertEquals(867.3, row!!.value, 1.0)
        assertEquals(925.45, row.limit, 1.0)
        assertTrue("thickening to 700 mm must clear the one-way shear check", row.isSafe)
    }

    @Test fun theIsolatedFootingKeepsItsOwnRequestedDepth() {
        // The field belongs to the combined page: a single footing must not inherit it.
        val isolated = engine.calculateFooting(
            CalculatorEngine.FootingType.ISOLATED, 1500.0, 25.0, 360.0, 200.0, 400.0, 400.0, DesignCode.ECP, coverMm = 50.0,
            ps = 1000.0, combinedThickness = 900.0
        )
        assertTrue("isolated thickness ${isolated.thickness}", isolated.thickness < 900.0)
    }
}
