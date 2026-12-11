package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.TankSiteInputs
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
        val app = ACITank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)
        assertEquals(500.0, app.baseThickness, 1e-9)
        assertEquals(1000.0, app.baseReinforcement.astRequired, 0.5)
        assertEquals(111.0, app.baseReinforcement.spacing, 1e-9)
        assertEquals(27.5, app.concreteVolume, 1e-9)
        assertTrue(app.codeRefs.any { it.startsWith("BASE THICKNESS: 500 mm, CHOSEN BY THE APP (B/10") })

        // Entered 400 mm: used as entered, thinner than the app's own rule, so the moment grows and the floor no longer
        // governs - 1121.1 mm2/m at 12 mm at 100 on 25.0 m3 - and the sheet states both numbers so the thinner base
        // cannot read as the app's choice.
        val entered = ACITank().calculateTank(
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
