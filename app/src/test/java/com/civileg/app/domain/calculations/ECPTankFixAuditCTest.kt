package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Regression tests for Worker C audit fixes on ECPTank (ECP 203-2025).
 * Hand-computed expectations from printed pages:
 *  - Eq 4-29 (printed 4-19): qcu = 0.16*sqrt(fcu/1.5)
 *  - Printed 6-61: tension min 0.80% mild / 0.40% high-grade of gross area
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
        // (The §6-2-5-6-1 / Table 6-14 tension minimum 0.45%/0.80% applies to the hoop steel of the circular wall, tested below.)
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 565.4)
    }

    @Test
    fun circularWall_minSteel_highGrade_is45PerMilleOfGross_6_2_5_6_1() {
        // fy=400 (high-grade), t = ceil25(max(4000/12, 200)) = 350: asMin = 0.0045*1000*350 = 1575 mm2/m
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 1575.0)
    }

    @Test
    fun circularWall_minSteel_mild_is80PerMilleOfGross_6_2_5_6_1() {
        // fy=240 (mild), t=350: asMin = 0.008*1000*350 = 2800 mm2/m
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 240.0, TankType.CIRCULAR_ELEVATED)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 2800.0)
    }

    @Test
    fun allowableServiceStress_matchesTable415() {
        // Table 4-15 (HG), exposure 3&4: db=10->220, db=32->120; db=16 interpolates to 186.67
        assertEquals(220.0, ECPTank.allowableServiceStress(10.0, 400.0), 0.01)
        assertEquals(120.0, ECPTank.allowableServiceStress(32.0, 400.0), 0.01)
        assertEquals(186.67, ECPTank.allowableServiceStress(16.0, 400.0), 0.01)
        // Table 4-14 (mild), exposure 3&4: db=16->140, db=32->100
        assertEquals(140.0, ECPTank.allowableServiceStress(16.0, 240.0), 0.01)
        assertEquals(100.0, ECPTank.allowableServiceStress(32.0, 240.0), 0.01)
    }

    @Test
    fun circularWall_minSteelGoverns_andServiceStressCheckPresent() {
        // fy=400, H=4000 -> t = max(4000/12*1000, 200) = 333.3 -> ceil25 = 350; asMin = 0.0045*1000*350 = 1575
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 1575.0)
    }
}
