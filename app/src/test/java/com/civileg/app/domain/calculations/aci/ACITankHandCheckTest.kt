package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI tank wall, same hand case as SBC (same ACI 318-14 basis):
 *   phi_flexure = 0.90 (ACI 318-14 Table 21.2.1; was 0.65 mis-cited to ACI 350-06 -> 38% excess steel)
 *   d = 290mm, Mu = 98.11 kNm/m, rho = 0.00335 < rhoMin = 0.0035 -> asRequired = 1015.0 mm2/m
 *   (before the phi fix the engine required 1364.6 AND under-provided 785.4 mm2/m via the spacing clamp:
 *    18x10mm@100. Both defects made the same wall unsafe-looking/unsafe in different runs.)
 *   bar pick: 12mm, n = 9, sp = 111mm -> provided 1018.9 >= 1015.0
 *   crack fs = 271.1 MPa > 240 -> FAILS honestly
 */
class ACITankHandCheckTest {
    private val r = ACITank().calculateTank(5000.0, 5000.0, 4000.0, 3500.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)

    @Test fun wallSteelMinGovernedAndProvided() {
        assertEquals(1015.0, r.wallReinforcement.astRequired, 0.5)
        assertEquals(1018.89, r.wallReinforcement.astProvided, 0.5)
        assertTrue(r.wallReinforcement.astProvided >= r.wallReinforcement.astRequired)
    }

    @Test fun crackCheckHonestFail() {
        val crack = r.safetyChecks.first { it.name == "Crack Control (fs)" }
        assertEquals(271.14, crack.value, 0.1)
        assertFalse(crack.isSafe)
    }
}
