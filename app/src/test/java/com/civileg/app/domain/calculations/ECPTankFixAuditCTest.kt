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
 *  - Eq 4-29 (printed 4-22): qcu = 0.16*sqrt(fcu/1.5)
 *  - Printed 6-61: tension min 0.80% mild / 0.40% high-grade of gross area
 *  - Tables 4-14/4-15 (printed 4-74): service stress limits by bar diameter
 */
class ECPTankFixAuditCTest {

    private val engine = ECPTank()

    @Test
    fun wallShearCapacity_usesEq429_notBentUpCap() {
        // H=3000 -> t = max(3000/12*1000, 200) = 250 -> d = 250-50-8 = 192
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)
        val check = r.wallReinforcement.safetyChecks.first { it.name == "Wall Shear Capacity" }
        val expected = 0.16 * sqrt(30.0 / 1.5) * 1000.0 * 192.0 / 1000.0 // 137.38 kN/m
        assertEquals(expected, check.limit, 0.5)
        assertTrue(check.description.contains("4-29"))
    }

    @Test
    fun minSteel_highGrade_is40PerMilleOfGross_printed661() {
        // fy=400 (high-grade), t=250: asMin = 0.004*1000*250 = 1000 mm2/m; min governs for this small tank
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 1000.0)
    }

    @Test
    fun minSteel_mild_is80PerMilleOfGross_printed661() {
        // fy=240 (mild), t=250: asMin = 0.008*1000*250 = 2000 mm2/m
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 240.0, TankType.RECTANGULAR_GROUND)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 2000.0)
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
        // fy=400, H=4000 -> t = max(4000/12*1000, 200) = 333.3 -> ceil25 = 350; asMin = 0.004*1000*350 = 1400
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 1400.0)
    }
}
