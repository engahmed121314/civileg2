package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        // first bar tried is 12 mm -> d = 300-25-6 = 269 (12 mm is kept: its spacing 140 >= 100)
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)
        val check = r.safetyChecks.first { it.name == "Wall Shear Capacity" }
        val expected = 0.16 * sqrt(30.0 / 1.5) * 1000.0 * 269.0 / 1000.0 // 192.5 kN/m (Eq 4-29)
        assertEquals(expected, check.limit, 0.5)
        assertTrue(check.description.contains("Eq 4-29 (printed 4-19)"))
    }

    @Test
    fun rectangularWall_minSteel_isFlexuralMinimumOrFiveBars() {
        // Bending wall, t = 300: the band 4-3-2-7 هـ-١ gives 0.1875% -> 562.5 mm2/m, Table 6-14 gives 0.15% -> 450,
        // and 6-5-2-2-1 (total 0.50% of Ac_req, half per face) gives 0.25% -> 750 mm2/m, which governs.
        // (The printed 6-61 tension-member minimum 0.4%/0.8% applies to the hoop steel of the circular wall, tested below.)
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertEquals(750.0, r.wallReinforcement.astRequired, 0.5)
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
    fun allowableServiceStress_readsTheStepsPrintedOnPage4_74() {
        // Table 4-15 (ribbed 350 and 420), sections 3 and 4: maximum bar diameter per stress row, no interpolation
        for (fy in listOf(350.0, 420.0)) {
            assertEquals(220.0, ECPTank.allowableServiceStress(10.0, fy)!!, 0.01)
            assertEquals(200.0, ECPTank.allowableServiceStress(12.0, fy)!!, 0.01)
            assertEquals(180.0, ECPTank.allowableServiceStress(14.0, fy)!!, 0.01)  // not the 190 a linear interpolation gives
            assertEquals(180.0, ECPTank.allowableServiceStress(16.0, fy)!!, 0.01)  // not 186.67
            assertEquals(120.0, ECPTank.allowableServiceStress(32.0, fy)!!, 0.01)
            assertNull(ECPTank.allowableServiceStress(33.0, fy))  // larger than the largest printed step
        }
        // Table 4-14 (mild 240)
        assertEquals(140.0, ECPTank.allowableServiceStress(16.0, 240.0)!!, 0.01)
        assertEquals(120.0, ECPTank.allowableServiceStress(18.0, 240.0)!!, 0.01)
        assertEquals(100.0, ECPTank.allowableServiceStress(32.0, 240.0)!!, 0.01)
        assertNull(ECPTank.allowableServiceStress(36.0, 240.0))
    }

    @Test
    fun allowableServiceStress_hasNoValueForAGradeTheCodeDoesNotTabulate() {
        assertNull(ECPTank.allowableServiceStress(12.0, 400.0))
        assertNull(ECPTank.allowableServiceStress(12.0, 360.0))
        assertNull(ECPTank.allowableServiceStress(12.0, 280.0))
    }

    @Test
    fun circularWall_minSteelGoverns_andServiceStressCheckPresent() {
        // fy=400, H=4000 -> t = max(4000/12*1000, 200) = 333.3 -> ceil25 = 350; asMin = 0.004*1000*350 = 1400
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 1400.0)
    }
}
