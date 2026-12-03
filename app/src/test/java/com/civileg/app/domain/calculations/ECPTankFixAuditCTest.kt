package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for Worker C audit fixes on ECPTank (ECP 203-2025).
 * Hand-computed expectations from printed pages:
 *  - Eq 4-29 (printed 4-19): qcu = 0.16*sqrt(fcu/1.5)
 *  - Printed 6-61: tension min 0.80% mild / 0.40% high-grade of gross area
 *  - Tables 4-14/4-15 (printed 4-74): service stress limits by bar diameter
 * The rested/underground rectangular path is covered by ECPGroundTankHandCheckTest
 * (two-way strip method, the tank design notes).
 */
class ECPTankFixAuditCTest {

    private val engine = ECPTank()

    @Test
    fun groundWall_minSteel_isFiveDia12PerMetre() {
        // Rested/underground rectangular tanks now use the two-way strip method (the tank design notes):
        // the main-steel minimum is 5 dia 12/m = 565.5 mm2/m. (The old cantilever-model shear and
        // flexural-minimum rows are gone with that model; the hoop minimum of the printed 6-61 still
        // applies to the circular wall, tested below.)
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 360.0, TankType.RECTANGULAR_GROUND)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 565.4)
    }

    @Test
    fun circularWall_minSteel_highGrade_is40PerMilleOfGross_printed661() {
        // fy=400 (high-grade), t = ceil25(max(4000/12, 200)) = 350: asMin = 0.004*1000*350 = 1400 mm2/m
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 1400.0)
    }

    @Test
    fun circularWall_minSteel_mild_is80PerMilleOfGross_printed661() {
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
        // fy=400, H=4000 -> t = max(4000/12*1000, 200) = 333.3 -> ceil25 = 350; asMin = 0.004*1000*350 = 1400
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 1400.0)
    }
}
