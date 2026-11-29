package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP tank wall, hand case: L=B=5m, H=4m, hW=3.5m, fcu=30, fy=400, RECTANGULAR_GROUND.
 *   t = ceil(H/12/25)*25 = 350mm
 *   Mu = 9.81*3.5^3/6 * 1.6 = 112.13 kNm/m (service 70.08)
 *   asRequired = 1164.6 mm2/m (ECP2025Flexure, harness-reproduced)
 *   bar pick: 14mm -> n = ceil(1164.6/153.94) = 8, sp = floor(125/10)*10 = 120mm
 *   provided = 1000/120 * 153.94 = 1282.8 mm2/m >= 1164.6 (old coerceIn clamps could under-provide)
 *   shear: Vu = 9.81*3.5^2/2 * 1.6 = 96.14 kN/m; qcu = 0.16*sqrt(30/1.5) = 0.7155 MPa (Eq 4-29 printed 4-25)
 *          Vc = 0.7155*1000*292/1000 = 208.94 kN/m -> safe
 */
class ECPTankHandCheckTest {
    private val r = ECPTank().calculateTank(5000.0, 5000.0, 4000.0, 3500.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)

    @Test fun wallSteelProvidedCoversRequired() {
        assertEquals(1164.63, r.wallReinforcement.astRequired, 0.5)
        assertEquals(1282.82, r.wallReinforcement.astProvided, 1.0)
        assertTrue(r.wallReinforcement.astProvided >= r.wallReinforcement.astRequired)
    }

    @Test fun wallShearFactoredDemandVsEq429() {
        val shear = r.safetyChecks.first { it.name == "Wall Shear Capacity" }
        assertEquals(96.14, shear.value, 0.05)
        assertEquals(208.94, shear.limit, 0.05)
        assertTrue(shear.isSafe)
    }
}
