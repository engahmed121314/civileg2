package com.civileg.app.domain.calculations.sbc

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
 *   scope: SBC 304-CR-18 1.4.8 is printed in the code and is carried as a code note; every row on the
 *          page is a computed check, so the page reads SAFE when they all pass.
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

    @Test fun scopeStatementIsACodeNoteAndEveryRowIsComputed() {
        assertTrue("1.4.8 stays on the sheet as a printed code statement",
            r.codeNotes.any { it.contains("SBC 304-CR-18 1.4.8") && it.contains("does not apply") })
        assertTrue("every row is a computed check", r.safetyChecks.none { it.notAssessed })
        assertTrue(r.assessmentComplete)
        assertTrue(r.isSafe)
        assertFalse(r.hasFailedCheck)
    }

    @Test fun undergroundUpliftIsCheckedOnTheTable5_3_1DeadLoadFactor() {
        val u = SBCTank().calculateTank(5000.0, 5000.0, 4000.0, 3500.0, 30.0, 400.0, TankType.RECTANGULAR_UNDERGROUND)
        val up = u.safetyChecks.first { it.name == "Uplift Safety Factor" }
        assertFalse(up.notAssessed)
        assertEquals(1.0 / 0.9, up.limit, 1e-9)
        assertTrue(up.description.contains("Table 5.3.1"))
        // 5x5x4 m, 350 mm walls, 500 mm base: 0.9 x self-weight is below the buoyancy, so the row fails.
        assertFalse(up.isSafe)
        assertTrue(u.hasFailedCheck)
    }
}
