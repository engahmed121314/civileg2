package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand-check anchors for the circular tank method (the tank design notes' circular Example 1:
 * elevated tank D = 5 m, H = 4 m, water depth 4 m, fcu = 25, fy = 360).
 * Worked by hand from the notes' printed solution:
 *  - shell fixed-end moment at the wall base = 5.09 kN.m/m; wall stiffness Kw = 2.56e-3 E;
 *    distribution factor at the joint = 0.695; final joint moment = 27.34 kN.m/m;
 *    wall base shear = 61.23 kN/m (inward); max ring tension = 60.46 kN/m
 *  - floor: N.F. = wf r/2 = 59.38 kN/m tension, radial moment at center = 32.03, at edge = 2.34 kN.m/m
 *  - Sec 1-1 (wall base): t = sqrt(M*10^3/0.30) + 40 = 342 -> 350 mm; ft = 1.51 < fct = 1.76 MPa;
 *    Mu = 41.01, Tu = 91.84, es = 0.312 m, Mus = 28.61, C1 = 9.16 -> As = 710 mm2/m -> 7 dia 12/m
 *  - ring at max tension: As = 1.5 T/(0.93 fy/1.15) split over two faces < the 5 dia 10/m per face minimum
 *  - floor center: As = 917 mm2/m -> 9 dia 12/m (the notes' printed page for this line is lost in the
 *    scan; the formula is anchored on the notes' other circular examples)
 * Tolerances cover the notes' table-row rounding; the engine solves the shell at the actual H^2/(D.tw).
 */
class ECPCircularTankHandCheckTest {

    private val engine = ECPTank()

    private fun example1() = engine.calculateTank(
        length = 5000.0, width = 5000.0, height = 4000.0, waterDepth = 4000.0,
        fcu = 25.0, fy = 360.0, type = TankType.CIRCULAR_ELEVATED
    )

    private fun row(r: com.civileg.app.domain.calculations.base.TankResult, name: String) =
        r.safetyChecks.first { it.name == name }

    @Test fun example1_thicknesses() {
        val r = example1()
        assertEquals(350.0, r.wallThickness, 1e-9)
        assertEquals(300.0, r.baseThickness, 1e-9)
    }

    @Test fun example1_analysisActions() {
        val r = example1()
        assertEquals(27.34, r.maxMomentWall, 0.10)
        assertEquals(61.23, r.maxShearWall, 0.10)
    }

    @Test fun example1_wallBaseStage1() {
        val r = example1()
        val c = row(r, "Stage I Water-Tightness (Wall base VL (water))")
        assertEquals(1.514, c.value, 0.01)
        assertEquals(1.7647, c.limit, 0.001)
        assertTrue(c.isSafe)
    }

    @Test fun example1_wallBaseStage2() {
        val r = example1()
        val c = row(r, "Stage II Steel (Wall base VL (water))")
        assertEquals(710.0, c.limit, 10.0)
        assertEquals(7 * 113.097, c.value, 0.1) // 7 dia 12/m
        assertTrue(c.isSafe)
    }

    @Test fun example1_ringTakesTheMinimum() {
        val r = example1()
        // 1.5 x 60.46 / (0.93 x 360/1.15) = 311.5 mm2/m total < the 5 dia 10/m per face minimum (785.4 total)
        val c = row(r, "Stage II Ring Steel (Wall ring at max tension)")
        assertEquals(785.4, c.limit, 0.5)
        assertEquals(785.4, c.value, 0.5)
        assertTrue(c.isSafe)
    }

    @Test fun example1_floorCenterStage2() {
        val r = example1()
        val c = row(r, "Stage II Steel (Floor center (water))")
        assertEquals(917.0, c.limit, 15.0)
        assertEquals(9 * 113.097, c.value, 0.1) // 9 dia 12/m
        assertTrue(c.isSafe)
    }

    @Test fun example1_isFullyAssessedAndSafe() {
        val r = example1()
        assertTrue(r.assessmentComplete)
        assertTrue(r.safetyChecks.none { it.notAssessed })
        assertFalse(r.safetyChecks.any { !it.isSafe })
        assertTrue(r.isSafe)
    }
}
