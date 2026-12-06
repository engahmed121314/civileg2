package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Regression tests for Worker C audit fixes on ECPTank (ECP 203-2025).
 * Hand-computed expectations from printed pages:
 *  - Eq 4-29 (printed 4-19): qcu = 0.16*sqrt(fcu/1.5)
 *  - Clause 4-3-4-7 (e)(1): 0.15% (t < 200) to 0.30% (t >= 600) per face and direction, linear between
 *  - Clause 6-2-5-6-2: horizontal steel 0.30% (fy 240) / 0.25% (fy 350 and above) of the actual section
 *  - Tables 4-14/4-15 (printed 4-74): service stress limits by bar diameter
 */
class ECPTankFixAuditCTest {

    private val engine = ECPTank()

    @Test
    fun wallShearCapacity_usesEq429_notBentUpCap() {
        // Rectangular wall design (cantilever, stack sizing): H=3000 -> t = max(H/10, 250) = 300; cover 25 (Table 4-13, fcu>25);
        // first bar tried is 12 mm -> d = 300-25-6 = 269 (steel 5 bars/m governs, spacing 200 >= 100, so 12 mm is kept)
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)
        val check = r.safetyChecks.first { it.name == "Wall Shear Capacity" }
        val expected = 0.16 * sqrt(30.0 / 1.5) * 1000.0 * 269.0 / 1000.0 // 192.5 kN/m (Eq 4-29)
        assertEquals(expected, check.limit, 0.5)
        assertTrue(check.description.contains("Eq 4-29 (printed 4-19)"))
    }

    @Test
    fun rectangularWall_minSteel_isFlexuralMinimumOrFiveBars() {
        // Bending wall: rho_min(t=300) = 0.0015+0.0015*(100/400) = 0.001875 -> 562.5 mm2/m; 5 bars 12 mm = 565.5 mm2/m governs.
        // (The printed 6-61 tension-member minimum 0.4%/0.8% applies to the hoop steel of the circular wall, tested below.)
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 565.4)
    }

    @Test
    fun circularWall_hoopMinimum_isTheWaterRetainingPerFaceBand() {
        // t = ceil25(max(4000/12, 200)) = 350 mm; the band at 350 mm is 0.15 + 0.15*(150/400) = 0.20625% per face
        // = 721.9 mm2/m, and the hoop tension (103 kN/m, 415 mm2/m) is below it, so the minimum governs.
        // Re-baselined from 1400 mm2/m: that was 0.40% of b*t, the wholly-in-compression vertical total.
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        assertEquals(721.9, r.wallReinforcement.astRequired, 0.5)
    }

    @Test
    fun circularWall_hoopMinimum_doesNotFollowTheMildSteelTotal() {
        // fy=240: the horizontal column is 0.30% total, half of it is 0.15%, and the band at 350 mm is 0.20625%,
        // so the band still governs: 721.9 mm2/m. Re-baselined from 2800 mm2/m, which was the mild wholly-in-tension
        // vertical total.
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 240.0, TankType.CIRCULAR_ELEVATED)
        assertEquals(721.9, r.wallReinforcement.astRequired, 0.5)
        assertEquals(0.0030, ECPTank.rhoHorizontalTotal(240.0), 1e-12)
        assertEquals(0.0025, ECPTank.rhoHorizontalTotal(420.0), 1e-12)
    }

    @Test
    fun allowableServiceStress_isTabulatedNotInterpolated() {
        // Table 4-15 (fy 350 / 420), exposure 3&4: db=10->220, 12->200, 18->180, 22->160, 25->140, 32->120.
        // A diameter between two tabulated ones takes the next larger row: 14 -> the 18 mm row (180, was 193.33
        // interpolated), 16 -> 180 (was 186.67), 20 -> 160 (was 170).
        assertEquals(220.0, ECPTank.allowableServiceStress(10.0, 350.0), 0.01)
        assertEquals(200.0, ECPTank.allowableServiceStress(12.0, 420.0), 0.01)
        assertEquals(180.0, ECPTank.allowableServiceStress(14.0, 350.0), 0.01)
        assertEquals(180.0, ECPTank.allowableServiceStress(16.0, 420.0), 0.01)
        assertEquals(160.0, ECPTank.allowableServiceStress(20.0, 350.0), 0.01)
        assertEquals(120.0, ECPTank.allowableServiceStress(32.0, 420.0), 0.01)
        // Table 4-14 (fy 240), exposure 3&4: db=16->140, 20->120, 32->100; 18 -> the 20 mm row (120, was 130
        // interpolated), 22 -> 100 (was 116.67).
        assertEquals(140.0, ECPTank.allowableServiceStress(16.0, 240.0), 0.01)
        assertEquals(120.0, ECPTank.allowableServiceStress(18.0, 240.0), 0.01)
        assertEquals(100.0, ECPTank.allowableServiceStress(22.0, 240.0), 0.01)
        assertEquals(100.0, ECPTank.allowableServiceStress(32.0, 240.0), 0.01)
        // Not tabulated, never the nearest row: fy 400 and 500 are in neither table (240 / 350 / 420), and there
        // is no row above 32 mm.
        assertTrue(ECPTank.allowableServiceStress(10.0, 400.0).isNaN())
        assertTrue(ECPTank.allowableServiceStress(16.0, 500.0).isNaN())
        assertTrue(ECPTank.allowableServiceStress(40.0, 420.0).isNaN())
    }

    @Test
    fun circularWall_serviceStressRowIsPresentAndAssessed() {
        // The comparison the circular wall computes is a check row now, so it reaches the tank verdict.
        val assessed = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 420.0, TankType.CIRCULAR_ELEVATED)
        val row = assessed.safetyChecks.first { it.name == "Service Steel Stress (Crack)" }
        assertFalse("fy 420 is tabulated, so the row is assessed", row.notAssessed)
        assertTrue("the design meets the limit: ${row.value} / ${row.limit} MPa", row.isSafe)
        // Outside the tabulated grades the row reports and does not judge, the same rule as the rectangular wall.
        val untabulated = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        assertTrue(untabulated.safetyChecks.first { it.name == "Service Steel Stress (Crack)" }.notAssessed)
    }
}
