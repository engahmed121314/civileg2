package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
        // flexural-minimum rows are gone with that model.)
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 360.0, TankType.RECTANGULAR_GROUND)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 565.4)
    }

    @Test
    fun stripModelWallShear_isEq429_printed419() {
        // The strip model sizes the wall, but the wall still has a shear capacity to check:
        // Eq 4-29 on the reported wall thickness and its own d (cover Section 3, governing vertical bar).
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)
        val check = r.safetyChecks.first { it.name == "Wall Shear Capacity" }
        assertTrue(check.description.contains("Eq 4-29 (printed 4-19)"))
        assertTrue("wall thickness ${r.wallThickness}", r.wallThickness >= 250.0)
        assertTrue("Vc must be a real capacity, not zero: ${check.limit}", check.limit > 0.0)
        assertTrue("Vu must be the factored hydrostatic shear: ${check.value}", check.value > 0.0)
    }

    @Test
    fun circularWall_minSteel_isFiveDia12PerMetre() {
        // Circular tanks now use the notes' axisymmetric shell method: the wall vertical (main) steel
        // minimum is 5 dia 12/m = 565.5 mm2/m, the ring minimum 5 dia 10/m per face. The printed 6-61
        // gross-area percentages no longer drive the circular path, and mild steel is not tabulated
        // for water sections (the notes' beta_cr table needs st 360/520 or st 400/600).
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        val vl = r.safetyChecks.firstOrNull { it.name.startsWith("Stage II Steel (Wall base VL") }
        assertNotNull(vl)
        assertTrue("asRequired=${vl!!.limit}", vl.limit >= 565.4)
    }

    @Test
    fun allowableServiceStress_matchesTable415() {
        // Tables 4-14/4-15 state no interpolation: a non-tabulated diameter takes the next larger
        // tabulated row (same clamp as betaCr), never an interpolated value the code does not give.
        // Table 4-15 (HG), exposure 3&4: db=10->220, db=12->200, db=18->180, db=32->120
        assertEquals(220.0, ECPTank.allowableServiceStress(10.0, 400.0), 0.01)
        assertEquals(120.0, ECPTank.allowableServiceStress(32.0, 400.0), 0.01)
        assertEquals(180.0, ECPTank.allowableServiceStress(16.0, 400.0), 0.01) // 16 not tabulated -> 18 mm row
        assertEquals(180.0, ECPTank.allowableServiceStress(14.0, 400.0), 0.01) // 14 not tabulated -> 18 mm row
        // Table 4-14 (mild), exposure 3&4: db=16->140, db=32->100
        assertEquals(140.0, ECPTank.allowableServiceStress(16.0, 240.0), 0.01)
        assertEquals(100.0, ECPTank.allowableServiceStress(32.0, 240.0), 0.01)
    }

}
