package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Findings 15 (SBC/ACI) and 22 (ECP): heel moment and shear factor the soil over the
 * heel (dead) and the surcharge (live) separately; the heel shear was also reported
 * unfactored in the SBC/ACI twins.
 * ECP 203-2025 Eq 3-3 (printed 3-3): 1.4.D + 1.6.L. SBC 304-CR-18 Table 5.3.1 Eq (5.3.1b)
 * (printed p.32): 1.4.D + 1.7.L. SBCRetainingWall uses LF_DEAD = 1.4, LF_LIVE = 1.7;
 * ACIRetainingWall keeps ACI 318-14 5.3.1(b) 1.2/1.6.
 *
 * Fix 3 (2026-12-04) reworked the heel to the NET moment: the heel's own weight joins the
 * downward side (dead factor) and the upward bearing diagram under the heel now relieves
 * the moment at SERVICE (1.0); the face is stated (downward governing = TOP here). The
 * shear moved to d from the stem back face. Hand calc (shared input: H=3.0, tBase=0.4,
 * gamma=18, q=10, heel=1.3, B=2.2, toe=0.5, dry):
 *   soil = 46.8 kN/m2, self = 0.4x25 = 10.0; heel^2/2 = 0.845
 *   service bearing: qmax = 79.9933, qmin = 17.4749 kPa
 *   qFace(heel, x=0.9) = 54.4176 -> M_up,service = 54.4176x1.3^2/6 + 17.4749x1.3^2/3 = 25.1718 kNm/m
 *   ECP:  M_top = (56.8x1.4 + 10x1.6) x 0.845 - 25.1718 = 80.7144 - 25.1718 = 55.5426 kNm/m
 *         Vu at d=342mm (span 0.958): 95.52x0.958 - R_up(0.958) = 91.508 - 39.092 = 52.4164 kN/m
 *   SBC:  M_top = (56.8x1.4 + 10x1.7) x 0.845 - 25.1718 = 81.5594 - 25.1718 = 56.3876 kNm/m
 *         Vu at d=315mm (span 0.985): 96.52x0.985 - R_up(0.985) = 95.072 - 39.816 = 55.2565 kN/m
 *   ACI:  M_top = (56.8x1.2 + 10x1.6) x 0.845 - 25.1718 = 71.1152 - 25.1718 = 45.9434 kNm/m
 *         Vu at d=315mm (span 0.985): 84.16x0.985 - R_up(0.985) = 82.898 - 39.816 = 43.0819 kN/m
 */
class RetainingWallHeelSurchargeTest {

    private fun input() = RetainingWallInput(
        wallHeight = 3.0,
        stemBaseThickness = 0.4,
        stemTopThickness = 0.25,
        baseWidth = 2.2,
        baseThickness = 0.4,
        toeLength = 0.5,
        heelLength = 1.3,
        soilDensity = 18.0,
        frictionAngle = 30.0,
        surchargeLoad = 10.0,
        waterTableDepth = 5.0,
        fcu = 25.0,
        fy = 400.0,
        baseFrictionCoeff = 0.5,
        soilBearingCapacity = 200.0
    )

    @Test
    fun sbcHeelFactorsSurchargeAsLive() {
        val r = SBCRetainingWall().designRetainingWall(input())
        assertEquals(56.3876, r.heelMoment, 0.01)
        assertEquals(55.2565, r.heelShear, 0.01)
    }

    @Test
    fun aciHeelFactorsSurchargeAsLive() {
        val r = ACIRetainingWall().designRetainingWall(input())
        assertEquals(45.9434, r.heelMoment, 0.01)
        assertEquals(43.0819, r.heelShear, 0.01)
    }

    @Test
    fun ecpHeelFactorsSurchargeAsLive() {
        val r = ECPRetainingWall().designRetainingWall(input())
        assertEquals(55.5426, r.heelMoment, 0.01)
        assertEquals(52.4164, r.heelShear, 0.01)
    }
}
