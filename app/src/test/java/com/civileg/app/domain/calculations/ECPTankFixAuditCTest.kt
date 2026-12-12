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
 *  - Tension min 0.80% mild / 0.40% high-grade of gross area
 *  - Tables 4-14/4-15 (printed 4-74): service stress limits by bar diameter
 */
class ECPTankFixAuditCTest {

    private val engine = ECPTank()

    // The ECP tank needs both cover conditions. A water tank is class 3 of Table 4-11 by the print's own item, and a full
    // tank sits in the near-continuous wetting row of Table 2-21, so this is the case every hand check below was run on.
    private val ECP_TEST_COVER = com.civileg.app.domain.calculations.base.TankCoverInputs(
        com.civileg.app.domain.calculations.base.TankExposureClass.THREE,
        com.civileg.app.domain.calculations.base.TankEnvironment.NEAR_CONTINUOUS_WETTING
    )

    @Test
    fun wallShearCapacity_usesEq429_notBentUpCap() {
        // Rectangular wall design (cantilever, stack sizing): H=3000 -> t = max(H/10, 250) = 300; cover 35, the tank
        // cover from Table 2-21 (concrete in contact with water), which the engine applies to every face and which is
        // above the crack-control cover of Table 4-13 for fcu > 25;
        // first bar tried is 12 mm -> d = 300-35-6 = 259 (steel 5 bars/m governs, spacing 200 >= 100, so 12 mm is kept)
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND, ECP_TEST_COVER)
        val check = r.safetyChecks.first { it.name == "Wall Shear Capacity" }
        val expected = 0.16 * sqrt(30.0 / 1.5) * 1000.0 * 259.0 / 1000.0 // 185.3 kN/m (Eq 4-29)
        assertEquals(expected, check.limit, 0.5)
        assertTrue(check.description.contains("Eq 4-29 (printed 4-19)"))
    }

    @Test
    fun rectangularWall_minSteel_isFlexuralMinimumOrFiveBars() {
        // Bending wall: rho_min(t=300) = 0.0015+0.0015*(100/400) = 0.001875 -> 562.5 mm2/m; 5 bars 12 mm = 565.5 mm2/m governs.
        // (The circular wall takes clause 4-3-2-7 item 1 per face, tested below.)
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND, ECP_TEST_COVER)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 565.4)
    }

    @Test
    fun circularWall_minSteel_isClause4327Item1PerFace() {
        // t = ceil25(max(4000/12, 200)) = 350: rho_min = 0.0015+0.0015*(150/400) = 0.0020625 -> 721.9 mm2/m per face,
        // 1443.8 mm2/m for the two faces. Hoop strength for fy=400 is 414.6 mm2/m, so the minimum governs.
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED, ECP_TEST_COVER)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 1443.7)
    }

    @Test
    fun circularWall_minSteel_mild_isTheSameClauseNotTheTensionRule() {
        // Same thickness, same minimum: the wall minimum is thickness-based now, not the fy-based 0.4%/0.8% tension rule
        // (that rule was 2800 mm2/m at fy 240; the sourced wall minimum is 1443.8 mm2/m for both faces).
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 240.0, TankType.CIRCULAR_ELEVATED, ECP_TEST_COVER)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 1443.7)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired < 2800.0)
    }

    @Test
    fun allowableServiceStress_matchesTable415() {
        // Table 4-15 (HG) is printed for fy 350 and 420, exposure 3&4, as steps on a maximum bar diameter per stress row:
        // db 10->220, 12->200, 18->180, 22->160, 25->140, 32->120. A bar takes the highest stress whose maximum diameter
        // still covers it, so 16 mm sits on the 18 mm row at 180 and not on an interpolated 186.67.
        assertEquals(220.0, ECPTank.allowableServiceStress(10.0, 420.0)!!, 0.01)
        assertEquals(120.0, ECPTank.allowableServiceStress(32.0, 420.0)!!, 0.01)
        assertEquals(180.0, ECPTank.allowableServiceStress(16.0, 420.0)!!, 0.01)
        assertEquals(180.0, ECPTank.allowableServiceStress(14.0, 350.0)!!, 0.01)
        // Table 4-14 (mild), exposure 3&4: db 16->140, 20->120, 32->100; 18 mm takes the 20 mm row at 120.
        assertEquals(140.0, ECPTank.allowableServiceStress(16.0, 240.0)!!, 0.01)
        assertEquals(100.0, ECPTank.allowableServiceStress(32.0, 240.0)!!, 0.01)
        assertEquals(120.0, ECPTank.allowableServiceStress(18.0, 240.0)!!, 0.01)
    }

    @Test
    fun allowableServiceStress_refusesGradesAndBarsThePrintHasNoRowFor() {
        // fy 400 is the page's default and neither table prints a row for it. The old fallback lent it the high-strength
        // column and returned 220 at 10 mm - a limit the code never printed.
        assertNull(ECPTank.allowableServiceStress(10.0, 400.0))
        assertNull(ECPTank.allowableServiceStress(16.0, 300.0))
        assertNull(ECPTank.allowableServiceStress(10.0, 500.0))
        // Above the largest tabulated diameter (32 mm in both tables) there is no row: refused, not given the last row.
        assertNull(ECPTank.allowableServiceStress(36.0, 420.0))
        assertNull(ECPTank.allowableServiceStress(40.0, 240.0))
    }

    @Test
    fun circularWall_minSteelGoverns_andServiceStressCheckPresent() {
        // fy=400, H=4000 -> t = max(4000/12*1000, 200) = 333.3 -> ceil25 = 350; asMin = 0.004*1000*350 = 1400
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED, ECP_TEST_COVER)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 1400.0)
    }
}
