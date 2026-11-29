package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC tank wall, hand case: L=B=5m, H=4m, hW=3.5m, fcu=30 (f'c=24), fy=400, RECTANGULAR_GROUND.
 *   t = 350mm, d = 350-50-10 = 290mm
 *   Mu = 9.81*3.5^3/6 * 1.4 = 98.11 kNm/m (fluid factor 1.4 = SBC 304-CR-18 5.3.7(a), printed p.30)
 *   Rn = 1.296, rho = 0.00335 < rhoMin = max(0.002, 0.25*sqrt(24)/400, 1.4/400) = 0.0035 (ACI 318-14 9.6.1.2)
 *   asRequired = 0.0035*1000*290 = 1015.0 mm2/m (the old 1.33*sqrt/fy typo made min steel 1.63% -> 4727)
 *   bar pick: 12mm -> n = ceil(1015/113.1) = 9, sp = floor(1000/9) = 111mm (no clamping)
 *   provided = 1000/111 * 113.1 = 1018.9 mm2/m >= 1015.0
 *   shear: Vu = 9.81*3.5^2/2 * 1.4 = 84.13; Vc = 0.75*0.17*sqrt(24)*290 = 181.14 kN/m -> safe
 *   crack: fs = 70.08e6/(1018.9*0.875*290) = 271.1 MPa > 240 -> FAILS honestly (was checked at FACTORED moment before)
 */
class SBCTankHandCheckTest {
    private val r = SBCTank().calculateTank(5000.0, 5000.0, 4000.0, 3500.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)

    @Test fun wallSteelMinGovernedAndProvided() {
        assertEquals(1015.0, r.wallReinforcement.astRequired, 0.5)
        assertEquals(1018.89, r.wallReinforcement.astProvided, 0.5)
        assertTrue(r.wallReinforcement.astProvided >= r.wallReinforcement.astRequired)
    }

    @Test fun wallShearAndHonestCrackFail() {
        val shear = r.safetyChecks.first { it.name == "Wall Shear" }
        assertEquals(84.12, shear.value, 0.05)
        assertEquals(181.14, shear.limit, 0.05)
        assertTrue(shear.isSafe)
        val crack = r.safetyChecks.first { it.name == "Crack Control (fs)" }
        assertEquals(271.14, crack.value, 0.1)
        assertFalse(crack.isSafe)
    }
}
