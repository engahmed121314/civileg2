package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rectangular ELEVATED tank hand case: L=B=5 m, H=3.0 m, hW=2.7 m, fcu=30, fy=420.
 * Sources: ECP 203-2025 Eq 3-3 (p.3-3, liquid factor 1.4), Tables 4-13, 4-14/4-15, p.4-75, Eq 4-29;
 *          Mostafa Elevated tanks notes 2008 (printed pp.3-5, 14, 22-23).
 *   Wall: t = max(H/10, 250) = 300 mm; cover 25 mm (Table 4-13, Section 3, fcu > 25)
 *     M = 9.81*2.7^3/6 = 32.18 ; Mu = 1.4*M = 45.05 kNm/m
 *     Φ12: d = 269; K = 45.05e6/(30*1000*269^2) = 0.02075; z = 262.6; betaCr = 0.83 (fy 420, 12 mm)
 *     As = 45.05e6/(0.83*(420/1.15)*262.6) = 566.0 mm2 ; rho_min = 0.1875% -> 562.5 ; 5Φ12 = 565.5
 *     n = 6 -> spacing 160 -> provided 706.9
 *     horizontal: max(562.5, 5Φ10 = 392.7) = 562.5 -> Φ10 n = 8, spacing 120
 *     shear: Vu = 1.4*9.81*2.7^2/2 = 50.06 ; Vc = 0.16*sqrt(30/1.5)*1000*269/1000 = 192.5
 *   Base floor: tf = 5000/16 = 312.5 -> 325 ; wf = 0.325*25 + 9.81*2.7 = 34.61 kN/m2 ; alpha = 0.5 (square)
 *     M_span = 0.5*34.61*25/8 - 32.18 = 21.90 ; M_support = 32.18 -> governs ; Mu = 45.05
 *     d = 325-25-6 = 294 ; As,flex = 515.8 ; rho_min = 0.19688% -> 639.8 governs ; n = 6 -> 160 -> 706.9
 */
class ECPTankHandCheckTest {
    private val r = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_ELEVATED, floorSupportConfirmed = true)
    private fun check(res: com.civileg.app.domain.calculations.base.TankResult, name: String) = res.safetyChecks.first { it.name == name }

    @Test fun thicknessAndCover() {
        assertEquals(300.0, r.wallThickness, 1e-9)
        assertEquals(325.0, r.baseThickness, 1e-9)
        assertEquals(25.0, r.coverMm, 1e-9)
    }

    @Test fun wallVerticalSteel() {
        assertEquals(566.0, r.wallReinforcement.astRequired, 0.5)
        assertEquals(12.0, r.wallReinforcement.barDiameter, 1e-9)
        assertEquals(160.0, r.wallReinforcement.spacing, 1e-9)
        assertEquals(706.9, r.wallReinforcement.astProvided, 0.5)
    }

    @Test fun wallHorizontalSteelIsTheSourcedMinimum() {
        assertEquals(10.0, r.wallReinforcement.tiesDiameter, 1e-9)
        assertEquals(120.0, r.wallReinforcement.tiesSpacing, 1e-9)
    }

    @Test fun wallShear() {
        val shear = check(r, "Wall Shear Capacity")
        assertEquals(50.06, shear.value, 0.05)
        assertEquals(192.5, shear.limit, 0.1)
        assertTrue(shear.isSafe)
    }

    @Test fun baseFloorStripModel() {
        assertEquals(32.18, r.maxMomentBase, 0.01)   // support moment governs (span 21.90)
        assertEquals(639.8, r.baseReinforcement.astRequired, 0.5)
        assertEquals(12.0, r.baseReinforcement.barDiameter, 1e-9)
        assertEquals(160.0, r.baseReinforcement.spacing, 1e-9)
    }

    private fun elevated(h: Double = 3000.0, hw: Double = 2700.0, fy: Double = 420.0, confirmed: Boolean = true) =
        ECPTank().calculateTank(5000.0, 5000.0, h, hw, 30.0, fy, TankType.RECTANGULAR_ELEVATED, confirmed)

    @Test fun inScopeConfirmedCaseIsFullySafe() {
        assertTrue(r.isSafe)
        assertTrue(r.assessmentComplete)
        assertFalse(r.hasFailedCheck)
    }

    @Test fun supportAssumptionIsNotSilentlyAccepted() {
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_ELEVATED)
        assertFalse(res.hasFailedCheck)
        assertFalse("unconfirmed floor support must not read as fully assessed", res.assessmentComplete)
        assertTrue(check(res, "Floor Support Confirmation").notAssessed)
    }

    @Test fun untabulatedFyIsNotAssessedNotAFailure() {
        for (fy in listOf(360.0, 400.0, 500.0)) {
            val res = elevated(fy = fy)
            assertFalse("fy=$fy is not a strength failure", res.hasFailedCheck)
            assertFalse("fy=$fy must not be fully assessed", res.assessmentComplete)
            assertTrue(check(res, "Crack-Control Table Grade (fy 240/350/420)").notAssessed)
        }
        assertFalse(check(r, "Crack-Control Table Grade (fy 240/350/420)").notAssessed)
    }

    @Test fun tallWallIsNotAssessedNotAFailure() {
        val res = elevated(h = 4000.0, hw = 3700.0)
        assertFalse(res.hasFailedCheck)
        assertFalse(res.assessmentComplete)
        assertTrue(check(res, "Cantilever Wall Scope (h <= 3.0 m)").notAssessed)
    }

    @Test fun floorOnSoilIsNotAssessedNotAFailure() {
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND, true)
        assertFalse(res.hasFailedCheck)
        assertFalse(res.assessmentComplete)
        assertTrue(check(res, "Floor Model (floor on wall supports)").notAssessed)
    }

    @Test fun actualStrengthFailureOutranksNotAssessed() {
        // Underground: floor on soil is NOT ASSESSED, but the buoyancy check is a real, computed failure (FS < 1.25).
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_UNDERGROUND, true)
        assertFalse(res.assessmentComplete)
        assertTrue(res.hasFailedCheck)
        assertFalse(res.isSafe)
        assertFalse(check(res, "Uplift Safety Factor").notAssessed)
    }

    @Test fun circularIsNeverUnqualifiedSafe() {
        val res = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.CIRCULAR_GROUND)
        assertFalse(res.assessmentComplete)
        assertTrue(check(res, "Circular Tank Method").notAssessed)
    }

    @Test fun engineVerdictLabels() {
        val eng = com.civileg.app.domain.calculations.utils.CalculatorEngine(io.mockk.mockk(relaxed = true))
        val ground = eng.designTank(com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType.RECTANGULAR_GROUND, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 420.0)
        assertEquals("NOT ASSESSED", ground.safetyCheck)
        assertFalse(ground.codeAcceptanceComplete)
    }

    @Test fun betaCrAndRhoMinTables() {
        val e = ECPTank()
        assertEquals(0.83, e.betaCr(12.0, 420.0), 1e-9)
        assertEquals(0.75, e.betaCr(16.0, 420.0), 1e-9)   // 16 mm takes the 18 mm row
        assertEquals(0.93, e.betaCr(12.0, 350.0), 1e-9)
        assertEquals(1.00, e.betaCr(16.0, 240.0), 1e-9)
        assertFalse(e.betaCrTabulated(400.0))
        assertEquals(0.0015, e.rhoMinSection3(150.0), 1e-12)
        assertEquals(0.001875, e.rhoMinSection3(300.0), 1e-12)
        assertEquals(0.003, e.rhoMinSection3(700.0), 1e-12)
        assertEquals(30.0, e.coverSection3(25.0), 1e-9)
    }
}
