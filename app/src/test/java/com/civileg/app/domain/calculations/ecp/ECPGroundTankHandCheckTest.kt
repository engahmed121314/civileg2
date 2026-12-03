package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rested (ground) rectangular tank hand case: Example 1 of the tank design notes.
 * L = B = 5 m, H = 4 m, full of water (hW = 4 m), fcu = 25, st 360/520.
 *
 * Hand chain (the tank design notes), reproduced value by value:
 *   tw pre = min(5, 4)*1000/16 = 250 mm ; tf pre = 5000/12 = 416.7 -> 450 mm
 *   pass 1 on tf = 450: f_net = 22.4 kN/m2 (tf cancels); floor Stage I raw t = 463.6 -> 500 mm
 *     triggers ONE re-analysis with the final tf (I_base/I_w = (500/250)^3 = 8).
 *   pass 2 on tf = 500: SigmaW = 1872.5 kN, f_gross = 74.9, f_net = 22.4 kN/m2
 *   r = 0.76*5/(0.87*4) = 1.09, alpha = 0.587, beta = 0.413
 *   FEM_ba = 27.30 (integral of the exact kernel; printed 27.42 from the notes' rounded
 *     coefficients), FEM_bc = 11.2*25/12 = 23.33, Df_ba = 0.19
 *   M_ba = 17.69 (printed 17.78); Ra = 11.92, Rb = 43.30 (printed 11.97 / 43.43)
 *   x(zero shear) = 2.01 m from the top, M+ = 16.01 (printed 16.07)
 *   floor span M = 11.2*25/8 + 17.69 = 52.69 (printed 52.78)
 *   N wall base = 0.25*4*25 = 25.0 ; N at x = 0.25*2.01*25 = 12.59 (printed 12.56)
 *   hz strip 1.0 m above base: w = 12.32 -> M_sup = 25.81, M_span = 12.90, T = 30.97
 *     (printed 25.63 / 12.81 / 30.75)
 *   Stage I (uncracked): floor t = 500 (ft = 1.351 <= fct = 1.800; printed ft 1.36,
 *     fct 1.76 with the eta = 1.7 shortcut); wall sec 4-4 needs t = 350 -> the reported
 *     wall thickness is 350; secs 2-2 / 3-3 / 5-5 stay 250
 *   Stage II (1.5 x working, J = 0.826, cover 40 mm):
 *     sec 1-1 As = 806.6 mm2/m at beta_cr(12) = 0.85 -> 8 dia 12/m = 904.8 mm2/m.
 *     (The printed example shows the designer's dia 16 choice: As = 918.88 at
 *      beta_cr(16) = 0.75 -> 5 dia 16/m. The engine's deterministic rule takes the
 *      smallest diameter inside the sourced 5-10 bars/m detailing range; both
 *      arrangements satisfy it, and the As value reproduces the printed one at dia 16.)
 *     secs 2-2 / 3-3 / 5-5 -> main minimum 5 dia 12/m; sec 4-4 As = 588.6 -> 6 dia 12/m
 *     (printed 6 dia 12/m)
 */
class ECPGroundTankHandCheckTest {

    private val r = ECPTank().calculateTank(
        5000.0, 5000.0, 4000.0, 4000.0, 25.0, 360.0, TankType.RECTANGULAR_GROUND, false
    )

    private fun check(name: String) = r.safetyChecks.first { it.name == name }

    @Test fun thicknessesMatchTheWorkedExample() {
        assertEquals(350.0, r.wallThickness, 1e-9)
        assertEquals(500.0, r.baseThickness, 1e-9)
        assertEquals(40.0, r.coverMm, 1e-9)
    }

    @Test fun stripAnalysisMatchesTheWorkedExample() {
        assertEquals(17.69, r.maxMomentWall, 0.02)   // M_ba (printed 17.78)
        assertEquals(43.30, r.maxShearWall, 0.02)    // R_b   (printed 43.43)
        assertEquals(100.0, r.capacityM3, 1e-9)
    }

    @Test fun stage1WaterTightnessRows() {
        val floor = check("Stage I Water-Tightness (Floor midspan (water))")
        assertEquals(1.351, floor.value, 0.01)
        assertEquals(1.800, floor.limit, 0.01)
        assertTrue(floor.isSafe)
        val base = check("Stage I Water-Tightness (Wall base (water))")
        assertEquals(1.599, base.value, 0.01)
        assertEquals(2.217, base.limit, 0.01)
        assertTrue(base.isSafe)
        val corner = check("Stage I Water-Tightness (Wall corner (water))")
        assertEquals(1.353, corner.value, 0.01)
        assertEquals(1.921, corner.limit, 0.01)
        assertTrue(corner.isSafe)
    }

    @Test fun stage2SteelRows() {
        val floor = check("Stage II Steel (Floor (sec 1-1))")
        assertEquals(904.779, floor.value, 0.5)
        assertEquals(806.626, floor.limit, 0.5)
        assertTrue(floor.isSafe)
        val vw = check("Stage II Steel (Wall vertical, water face)")
        assertEquals(565.487, vw.value, 0.5)
        assertEquals(565.487, vw.limit, 0.5)
        val hw = check("Stage II Steel (Wall horizontal, water face)")
        assertEquals(678.584, hw.value, 0.5)
        assertEquals(588.608, hw.limit, 0.5)
        assertTrue(r.safetyChecks.all { it.isSafe })
        assertTrue(r.isSafe)
        assertTrue(r.assessmentComplete)
        assertFalse(r.hasFailedCheck)
    }

    @Test fun reinforcementMappingToTheScreenFields() {
        // wall vertical = governing water-face section 2-2: 5 dia 12/m at 200 mm
        assertEquals(12.0, r.wallReinforcement.barDiameter, 1e-9)
        assertEquals(5, r.wallReinforcement.numberOfBars)
        assertEquals(200.0, r.wallReinforcement.spacing, 1e-9)
        // ties carry the governing horizontal set (sec 4-4): 6 dia 12/m at 160 mm
        assertEquals(12.0, r.wallReinforcement.tiesDiameter, 1e-9)
        assertEquals(160.0, r.wallReinforcement.tiesSpacing, 1e-9)
        // floor: 8 dia 12/m at 120 mm
        assertEquals(12.0, r.baseReinforcement.barDiameter, 1e-9)
        assertEquals(8, r.baseReinforcement.numberOfBars)
        assertEquals(120.0, r.baseReinforcement.spacing, 1e-9)
        assertEquals(806.626, r.baseReinforcement.astRequired, 0.5)
        assertEquals(904.779, r.baseReinforcement.astProvided, 0.5)
    }

    @Test fun sampleCaseGeometry_height43() {
        // The app's sample case (capacity 100 m3, height 4.3 m) lands on side = 5.0 m,
        // hW = 4.0 m: same water load as Example 1, taller wall.
        val s = ECPTank().calculateTank(5000.0, 5000.0, 4300.0, 4000.0, 25.0, 360.0, TankType.RECTANGULAR_GROUND, false)
        assertEquals(350.0, s.wallThickness, 1e-9)   // tw pre = min(5, 4.3)*1000/16 = 268.75 -> 300; sec 4-4 needs 350
        assertEquals(500.0, s.baseThickness, 1e-9)
        assertEquals(10.97, s.maxMomentWall, 0.02)   // I_base/I_w = (500/300)^3 = 4.63
        assertEquals(41.62, s.maxShearWall, 0.02)
        assertTrue(s.isSafe)
        assertTrue(s.assessmentComplete)
    }

    @Test fun undergroundAddsTheDuringRepairEarthCase() {
        val u = ECPTank().calculateTank(5000.0, 5000.0, 4000.0, 4000.0, 25.0, 360.0, TankType.RECTANGULAR_UNDERGROUND, false)
        // earth pressure ka = 1/3, gamma_soil = 18 kN/m3 on the empty tank; faces swap,
        // the horizontal frame works in compression (the tank design notes)
        val spanE = u.safetyChecks.first { it.name == "Stage I Water-Tightness (Wall span, earth case (water))" }
        assertEquals(0.957, spanE.value, 0.01)
        assertEquals(2.213, spanE.limit, 0.01)
        assertTrue(u.safetyChecks.any { it.name == "Stage II Steel (Wall base, earth case (air))" })
        assertTrue(u.safetyChecks.any { it.name == "Stage II Steel (Wall corner, earth case (air))" })
        // no bearing/uplift rows until the user enters soil data
        assertTrue(u.safetyChecks.none { it.name.contains("Soil Bearing") })
        assertTrue(u.safetyChecks.none { it.name.contains("Uplift") })
        assertTrue(u.isSafe)
        assertTrue(u.assessmentComplete)
    }

    @Test fun untabulatedSteelGradeIsRejected() {
        // beta_cr is tabulated for st 360/520 and st 400/600 only (the tank design notes)
        assertThrows(IllegalArgumentException::class.java) {
            ECPTank().calculateTank(5000.0, 5000.0, 4000.0, 4000.0, 25.0, 420.0, TankType.RECTANGULAR_GROUND, false)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ECPTank().calculateTank(5000.0, 5000.0, 4000.0, 4000.0, 25.0, 240.0, TankType.RECTANGULAR_UNDERGROUND, false)
        }
    }

    @Test fun secondGradeAndGeometry_fcu30_fy400() {
        // 6x4x3 m, hW 2.5, fcu 30, st 400/600: beta_cr(12) = 0.75 water / 0.92 air
        val d = ECPTank().calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND, false)
        assertEquals(250.0, d.wallThickness, 1e-9)
        assertEquals(400.0, d.baseThickness, 1e-9)
        assertEquals(4.87, d.maxMomentWall, 0.02)
        assertEquals(60.0, d.capacityM3, 1e-9)
        assertTrue(d.isSafe)
        assertTrue(d.assessmentComplete)
    }
}
