package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI tank wall, same hand case as SBC (same ACI 318-14 basis, as printed in SBC 304-CR-18):
 *   phi_flexure = 0.90 (ACI 318-14 Table 21.2.1; was 0.65 mis-cited to ACI 350-06 -> 38% excess steel)
 *   d = 290mm, Mu = 98.14 kNm/m, rho = 0.00335 < rhoMin = 0.0035 -> asRequired = 1015.0 mm2/m
 *   (before the phi fix the engine required 1364.6 AND under-provided 785.4 mm2/m via the spacing clamp:
 *    18x10mm@100. Both defects made the same wall unsafe-looking/unsafe in different runs.)
 *   bar pick: 12mm, n = 9, sp = 111mm -> provided 1018.9 >= 1015.0
 *   crack: fs = 271.1 MPa (unfactored M, 24.3.2.1) -> s,max = 267.4 mm (Table 24.3.2), s = 111 mm -> safe
 *   scope: ACI clauses verified only as printed in SBC 304-CR-18, whose 1.4.8 excludes tanks -> page never SAFE
 */
class ACITankHandCheckTest {
    private val r = ACITank().calculateTank(5000.0, 5000.0, 4000.0, 3500.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)

    @Test fun wallSteelMinGovernedAndProvided() {
        assertEquals(1015.0, r.wallReinforcement.astRequired, 0.5)
        assertEquals(1018.89, r.wallReinforcement.astProvided, 0.5)
        assertTrue(r.wallReinforcement.astProvided >= r.wallReinforcement.astRequired)
    }

    @Test fun crackRowIsSpacingLimitTable24_3_2() {
        val crack = r.safetyChecks.first { it.name == "Crack Control (spacing)" }
        // fs = 70.10e6/(1018.9*0.875*290) = 271.1 MPa; sMax = min(380*(280/271.14) - 2.5*50, 300*(280/271.14)) = min(267.4, 309.8)
        assertEquals(111.0, crack.value, 0.01)
        assertEquals(267.4, crack.limit, 0.1)
        assertTrue(crack.isSafe)
        assertFalse(crack.notAssessed)
    }

    @Test fun wallShearTable22551() {
        val shear = r.safetyChecks.first { it.name == "Wall Shear" }
        assertEquals(84.12, shear.value, 0.05)
        assertEquals(173.71, shear.limit, 0.05)
        assertTrue(shear.isSafe)
        assertFalse(shear.notAssessed)
    }

    @Test fun scopeRowForcesPageOffSafe() {
        val scope = r.safetyChecks.first { it.name == "Code Scope" }
        assertFalse(scope.isSafe)
        assertTrue(scope.notAssessed)
        assertFalse(r.assessmentComplete)
        assertFalse(r.hasFailedCheck)
        assertTrue(r.isSafe)
    }

    @Test fun upliftVerdictIsThePrinted09DeadLoad() {
        // SBC 301 2.3.2 carries the dead load at 0.9 (Eq. 2.3.2-6, -7) against the uplift at its nominal value,
        // so the limit is 1/0.9 = 1.111 and the row judges. 5 x 5 x 3 m underground: 0.934 < 1.111, a failure.
        val u = ACITank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_UNDERGROUND)
            .safetyChecks.first { it.name == "Uplift Safety Factor" }
        assertEquals(1.0 / 0.9, u.limit, 1e-9)
        assertFalse(u.notAssessed)
        assertFalse(u.isSafe)
        assertEquals(0.934, u.value, 0.01)
        assertTrue(u.description.contains("SBC 301 2.3.2"))
    }

}
