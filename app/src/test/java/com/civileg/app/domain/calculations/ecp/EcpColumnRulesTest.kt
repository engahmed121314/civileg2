package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hand-computed regression values. Clause cites: ECP 203-2025 scan PDF page / printed page. UNTESTED (not compiled in sandbox). */
class EcpColumnRulesTest {
    private val tol = 1e-9

    @Test fun eMin_eq411() { // max(0.05 t, 20)
        assertEquals(30.0, EcpColumnRules.minEccentricity(600.0), tol)  // 0.05*600=30
        assertEquals(20.0, EcpColumnRules.minEccentricity(300.0), tol)  // 15 < 20
        assertEquals(20.0, EcpColumnRules.minEccentricity(400.0), tol)  // 20 = 20
    }

    @Test fun radius_eq632() { //
        assertEquals(120.0, EcpColumnRules.radiusRect(400.0), tol)       // 0.30*400
        assertEquals(125.0, EcpColumnRules.radiusCircular(500.0), tol)   // 0.25*500
    }

    @Test fun lambdaILimits_table67() { //
        assertEquals(50.0, EcpColumnRules.shortLimitLambdaI(true), tol)
        assertEquals(35.0, EcpColumnRules.shortLimitLambdaI(false), tol)
    }

    @Test fun maxSteel_byPosition() { //; 400x400 = 160000 mm2
        assertEquals(6400.0, 160000.0 * EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.MIDDLE), 1e-6)
        assertEquals(8000.0, 160000.0 * EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.EDGE), 1e-6)
        assertEquals(9600.0, 160000.0 * EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.CORNER), 1e-6)
        assertEquals(12800.0, 160000.0 * EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.CORNER, atLap = true), 1e-6)
    }

    @Test fun minSteel_short_slender_general() { //
        assertEquals(1280.0, EcpColumnRules.minSteelArea(160000.0, 160000.0, false), 1e-6)            // 0.008*160000
        assertEquals(3728.0, EcpColumnRules.minSteelArea(160000.0, 160000.0, true, lambdaB = 40.0), 1e-6) // (0.25+0.052*40)=2.33%
        assertEquals(1840.0, EcpColumnRules.minSteelArea(160000.0, 160000.0, true, lambdaI = 60.0), 1e-6) // (0.25+0.015*60)=1.15%
        assertEquals(960.0, EcpColumnRules.minSteelArea(80000.0, 160000.0, false), 1e-6)  // 0.008*80000=640 < 0.006*160000=960 floor
    }

    @Test fun ties() { //
        assertEquals(200.0, EcpColumnRules.tieMaxSpacing(20.0), tol)  // 15*20=300 -> 200
        assertEquals(180.0, EcpColumnRules.tieMaxSpacing(12.0), tol)  // 15*12=180
        assertEquals(8.0, EcpColumnRules.tieMinDia(25.0), tol)        // 6.25 -> 8
        assertEquals(10.0, EcpColumnRules.tieMinDia(40.0), tol)       // 40/4
    }

    @Test fun alphaC_table612c_is_stepped_not_interpolated() {
        // The table prints 1.20 for a ratio not above 0.40, then 1.25 / 1.30 / 1.40 at 0.6 / 0.8 / 1.0, and gives no
        // value between its entries and no interpolation rule. A ratio between entries takes the row below it, which is
        // the conservative side: a smaller alpha_c makes the contour sum larger.
        assertEquals(1.20, EcpColumnRules.alphaC(0.3)!!.alphaC, tol)
        assertEquals(1.20, EcpColumnRules.alphaC(0.5)!!.alphaC, tol)
        assertEquals("Pu,applied/Pu up to 0.40", EcpColumnRules.alphaC(0.5)!!.label)
        assertEquals(1.25, EcpColumnRules.alphaC(0.6)!!.alphaC, tol)
        assertEquals(1.25, EcpColumnRules.alphaC(0.7)!!.alphaC, tol)
        assertEquals(1.30, EcpColumnRules.alphaC(0.9)!!.alphaC, tol)
        assertEquals(1.40, EcpColumnRules.alphaC(1.0)!!.alphaC, tol)
        assertNull("above the last row the table gives nothing", EcpColumnRules.alphaC(1.01))
    }

    @Test fun loadContour_eq647_hand_values() {
        // Pu,applied/Pu = 1000/2500 = 0.40 -> alpha_c 1.20. Mx = My = 60 against 100 each:
        // (0.6)^1.2 = 0.541696, twice = 1.083392 > 1, so the section fails the contour.
        val over = EcpColumnRules.loadContour(60.0, 60.0, 100.0, 100.0, 1000.0, 2500.0)
        assertTrue(over is EcpColumnRules.LoadContour.Formed)
        over as EcpColumnRules.LoadContour.Formed
        assertEquals(1.20, over.row.alphaC, tol)
        assertEquals(1.0834, over.utilization, 1e-3)
        assertFalse(over.passed)
        // The same capacities at 50 each: (0.5)^1.2 = 0.435275, twice = 0.870550, inside the contour.
        val inside = EcpColumnRules.loadContour(50.0, 50.0, 100.0, 100.0, 1000.0, 2500.0)
        inside as EcpColumnRules.LoadContour.Formed
        assertEquals(0.8706, inside.utilization, 1e-3)
        assertTrue(inside.passed)
    }

    @Test fun loadContour_refuses_what_it_cannot_form() {
        // No axial resistance: the table's ratio has no denominator.
        assertTrue(EcpColumnRules.loadContour(10.0, 10.0, 100.0, 100.0, 1000.0, 0.0) is EcpColumnRules.LoadContour.NotFormed)
        // Ratio above the table's last row.
        assertTrue(EcpColumnRules.loadContour(10.0, 10.0, 100.0, 100.0, 3000.0, 2000.0) is EcpColumnRules.LoadContour.NotFormed)
        // A demanded axis with no capacity at this Pu.
        assertTrue(EcpColumnRules.loadContour(10.0, 10.0, 0.0, 100.0, 1000.0, 2500.0) is EcpColumnRules.LoadContour.NotFormed)
        // A zero demand against a zero capacity is still zero demand, not a refusal.
        assertTrue(EcpColumnRules.loadContour(0.0, 10.0, 0.0, 100.0, 1000.0, 2500.0) is EcpColumnRules.LoadContour.Formed)
    }
}

/** CalculatorEngine hunk hand values: 400x400 ECP column, clear height 3000 mm: i = 0.30*400 = 120, lambda_i = 3000/120 = 25 <= 50, so not slender.
 *  Old rule: r = 400/sqrt12 = 115.47, lambda = 25.98 > 15 (was flagged slender). Circular D=500: i = 125, lambda_i = 3000/125 = 24. */
class EcpColumnSlendernessHandValuesTest {
    @Test fun lambdaI_rect_and_circ() {
        assertEquals(25.0, 3000.0 / EcpColumnRules.radiusRect(400.0), 1e-9)
        assertEquals(24.0, 3000.0 / EcpColumnRules.radiusCircular(500.0), 1e-9)
    }
}
