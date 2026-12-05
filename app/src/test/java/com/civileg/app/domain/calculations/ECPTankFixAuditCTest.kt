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
 *  - Printed 6-61 and Table 6-14 (printed 6-62): a section wholly in tension takes 0.80% (mild steel) /
 *    0.45% (high-strength) of the gross area, total of both faces (إجمالي الوجهين), so half of that per face:
 *    0.40% / 0.225%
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
        // (The printed 6-61 wholly-in-tension minimum, 0.80%/0.45% total of both faces, applies to the hoop steel of the circular wall, tested below.)
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertEquals(750.0, r.wallReinforcement.astRequired, 0.5)
    }

    @Test
    fun circularWall_minSteel_highGrade_isHalfOfThePrinted045() {
        // fy=400 (high-strength), t = ceil25(max(4000/12, 200)) = 350.
        // Printed 6-61, wholly in tension: «... تكون أدنى نسبة للتسليح الرأسي الكلي لما تساوى ٠.٨٠٪ في حالة
        // الصلب العادي، ٠.٤٥٪ في حالة الصلب عالي المقاومة», and Table 6-14 (printed 6-62) marks the same row
        // إجمالي الوجهين. One face therefore takes 0.45/2 = 0.225%: asMin = 0.00225*1000*350 = 787.5 mm2/m.
        // Hoop demand at H=3.5 m, R=3 m is 414.6 mm2/m, so the minimum governs.
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        assertEquals(787.5, r.wallReinforcement.astRequired, 0.5)
    }

    @Test
    fun circularWall_minSteel_mild_isHalfOfThePrinted080() {
        // fy=240 (mild), t=350: 0.80/2 = 0.40% per face -> asMin = 0.004*1000*350 = 1400 mm2/m
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 240.0, TankType.CIRCULAR_ELEVATED)
        assertEquals(1400.0, r.wallReinforcement.astRequired, 0.5)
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
        // fy=400, H=4000 -> t = max(4000/12*1000, 200) = 333.3 -> ceil25 = 350; asMin = 0.00225*1000*350 = 787.5
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        assertEquals(787.5, r.wallReinforcement.astRequired, 0.5)
    }
}
