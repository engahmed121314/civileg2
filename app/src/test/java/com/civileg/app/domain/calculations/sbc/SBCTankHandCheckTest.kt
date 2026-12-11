package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.TankSiteInputs
import com.civileg.app.domain.calculations.base.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC tank wall, hand case: L=B=5m, H=4m, hW=3.5m, fcu=30 (f'c=24), fy=400, RECTANGULAR_GROUND.
 *   t = 350mm, d = 350-50-10 = 290mm
 *   Mu = 9.81*3.5^3/6 * 1.4 = 98.14 kNm/m (fluid factor 1.4 = SBC 304-CR-18 5.3.7(a), printed)
 *   Rn = 1.296, rho = 0.00335 < rhoMin = max(0.002, 0.25*sqrt(24)/400, 1.4/400) = 0.0035 (ACI 318-14 9.6.1.2)
 *   asRequired = 0.0035*1000*290 = 1015.0 mm2/m (the old 1.33*sqrt/fy typo made min steel 1.63% -> 4727)
 *   bar pick: 12mm -> n = ceil(1015/113.1) = 9, sp = floor(1000/9) = 111mm (no clamping)
 *   provided = 1000/111 * 113.1 = 1018.9 mm2/m >= 1015.0
 *   shear (SBC 304-CR-18 Table 22.5.5.1, printed, least of a/b/c; lambda=1 normalweight):
 *     Vu = 9.81*3.5^2/2 * 1.4 = 84.12; rho_w = 1018.9/290000 = 0.003513; Vu*d/Mu = 84.12*0.29/98.14 = 0.2486
 *     (a) = (0.16sqrt24 + 17*0.003513*0.2486)*290 = 231.6; (b) = 244.6; (c) = 412.0 -> phiVc = 0.75*231.6 = 173.7 kN/m -> safe
 *     (the 0.17sqrt(f'c) form gave 181.14: printed in this edition only for members WITH axial load, Table 22.5.6.1)
 *   crack: fs = 70.10e6/(1018.9*0.875*290) = 271.1 MPa; Table 24.3.2: s,max = min(380(280/fs)-2.5cc, 300(280/fs)) = 267.4 mm; s = 111 mm -> safe
 *   scope: SBC 304-CR-18 1.4.8 excludes tanks -> Code Scope row notAssessed, page never SAFE
 */
class SBCTankHandCheckTest {
    private val r = SBCTank().calculateTank(5000.0, 5000.0, 4000.0, 3500.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)

    @Test fun wallSteelMinGovernedAndProvided() {
        assertEquals(1015.0, r.wallReinforcement.astRequired, 0.5)
        assertEquals(1018.89, r.wallReinforcement.astProvided, 0.5)
        assertTrue(r.wallReinforcement.astProvided >= r.wallReinforcement.astRequired)
    }

    @Test fun wallShearAndCrackSpacingRows() {
        val shear = r.safetyChecks.first { it.name == "Wall Shear" }
        assertEquals(84.12, shear.value, 0.05)
        assertEquals(173.71, shear.limit, 0.05)
        assertTrue(shear.isSafe)
        val crack = r.safetyChecks.first { it.name == "Crack Control (spacing)" }
        // fs = 70.10e6/(1018.9*0.875*290) = 271.1 MPa; sMax = min(380*(280/271.14) - 2.5*50, 300*(280/271.14)) = min(267.4, 309.8)
        assertEquals(111.0, crack.value, 0.01)
        assertEquals(267.4, crack.limit, 0.1)
        assertTrue(crack.isSafe)
        assertFalse(crack.notAssessed)
    }

    @Test fun scopeRowForcesPageOffSafe() {
        val scope = r.safetyChecks.first { it.name == "Code Scope" }
        assertFalse(scope.isSafe)
        assertTrue(scope.notAssessed)
        assertFalse(r.assessmentComplete)
        assertFalse(r.hasFailedCheck)
        assertTrue(r.isSafe)
    }

    @Test fun baseThicknessLineIsPrintedFromTheOneHome() {
        // The 5 x 5 m page takes B/10 = 500 mm, and the sheet says the app chose it. Same sentence as the ECP page,
        // from TankBaseThickness, so the three codes cannot state a base thickness differently.
        assertTrue(
            "the base thickness line must name the app and the proportion: ${r.codeRefs}",
            r.codeRefs.any { it.startsWith("BASE THICKNESS: 500 mm, CHOSEN BY THE APP (B/10, THE APP'S PROPORTION;") }
        )
        assertEquals(500.0, r.baseThickness, 1e-9)
    }

    @Test fun baseThicknessEnteredWinsAndIsSaidSo() {
        // The 5 x 5 x 3 m case, hW 2.70, fcu 30, fy 400. The app's proportion is B/10 = 500 mm, and at that thickness the
        // base steel is the Table 7.6.1.1 floor: 0.20% of b.t = 1000.0 mm2/m, 12 mm at 111, on 27.5 m3 of concrete.
        val app = SBCTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)
        assertEquals(500.0, app.baseThickness, 1e-9)
        assertEquals(1000.0, app.baseReinforcement.astRequired, 0.5)
        assertEquals(111.0, app.baseReinforcement.spacing, 1e-9)
        assertEquals(27.5, app.concreteVolume, 1e-9)
        assertTrue(app.codeRefs.any { it.startsWith("BASE THICKNESS: 500 mm, CHOSEN BY THE APP (B/10") })

        // Entered 400 mm: used as entered, thinner than the app's own rule, so the moment grows and the floor no longer
        // governs - 1121.1 mm2/m at 12 mm at 100 on 25.0 m3 - and the sheet states both numbers so the thinner base
        // cannot read as the app's choice.
        val entered = SBCTank().calculateTank(
            5000.0, 5000.0, 3000.0, 2700.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND,
            TankSiteInputs(baseThicknessMm = 400.0)
        )
        assertEquals(400.0, entered.baseThickness, 1e-9)
        assertEquals(1121.1, entered.baseReinforcement.astRequired, 0.5)
        assertEquals(100.0, entered.baseReinforcement.spacing, 1e-9)
        assertEquals(25.0, entered.concreteVolume, 1e-9)
        assertTrue(
            "an entered base must name the engineer and the proportion it departs from: ${entered.codeRefs}",
            entered.codeRefs.any {
                it.startsWith("BASE THICKNESS: 400 mm, ENTERED BY THE ENGINEER") &&
                    it.contains("B/10 WOULD GIVE 500 mm")
            }
        )
    }
}
