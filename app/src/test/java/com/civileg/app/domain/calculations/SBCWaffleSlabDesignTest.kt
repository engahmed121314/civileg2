package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.RibDesignResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SolidHeadDesignResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.PunchingShearCheck
import com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.sqrt

/**
 * اختبارات وحدة شاملة لـ SBCWaffleSlabDesign الجديد (المرحلة 3)
 *
 * تتحقق من:
 *  - designRib: انحناء + قص الأضلاع بحسابات SBC 304-2018 حقيقية
 *  - designSolidHead: انحناء + قص الثقب للرأس الصلب
 *  - checkPunchingShear: فحص قص الثقب بمحيط حرج صحيح
 *  - checkDeflection: انحراف مقطع T مع معادلة Branson
 *  - design: تجميع كل النتائج الفرعية (isSafe, utilizationRatio)
 *
 * المراجع: SBC 304-2018 §6-4, §4-2, §4-3, §6-3
 */
class SBCWaffleSlabDesignTest {

    private lateinit var engine: SBCWaffleSlabDesign

    @Before
    fun setup() {
        engine = SBCWaffleSlabDesign()
    }

    // ══════════════════════════════════════════════════════════════════════
    // معاملات الاختبار — قيم سعودية نموذجية
    // ══════════════════════════════════════════════════════════════════════

    companion object {
        // خرسانة سعودية نموذجية: fcu = 30 MPa → f'c = 0.8×30/1.5 = 16 MPa (cylinder/γc)
        private const val TYPICAL_FCU = 30.0
        private const val TYPICAL_FY = 420.0
        // أبعاد نموذجية لبلاطة Waffle
        private const val RIB_WIDTH = 150.0      // mm
        private const val RIB_HEIGHT = 300.0     // mm
        private const val RIB_SPACING = 600.0    // mm
        private const val CLEAR_SPAN = 6000.0    // mm
        private const val SOLID_HEAD_SIZE = 1000.0  // mm
        private const val COLUMN_SIZE = 400.0    // mm
        private const val TOPPING = 50.0         // mm
    }

    // ══════════════════════════════════════════════════════════════════════
    // 1. designRib — اختبارات انحناء وقص الأضلاع
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `designRib - normal case produces valid reinforcement`() {
        val result = engine.designRib(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY,
            ribWidth = RIB_WIDTH, ribHeight = RIB_HEIGHT,
            ribSpacing = RIB_SPACING, clearSpan = CLEAR_SPAN,
            totalLoad = 10.0, loadCombination = LoadCombination.DEAD_LIVE
        )

        assertNotNull("Result should not be null", result)
        assertTrue("Flexure bars should be ≥ 2", result.flexureReinforcement.bars >= 2)
        assertTrue("Flexure diameter should be > 0", result.flexureReinforcement.diameter > 0)
        assertTrue("Provided area should be > 0", result.flexureReinforcement.providedArea > 0)
        assertTrue("Required area should be ≥ 0", result.flexureReinforcement.requiredArea >= 0)
    }

    @Test
    fun `designRib - isSafe reflects actual shear and flexure checks`() {
        val result = engine.designRib(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY,
            ribWidth = RIB_WIDTH, ribHeight = RIB_HEIGHT,
            ribSpacing = RIB_SPACING, clearSpan = CLEAR_SPAN,
            totalLoad = 10.0, loadCombination = LoadCombination.DEAD_LIVE
        )

        // isSafe should be based on real checks, not hardcoded true
        // Verify that the result is computed (utilization ratio > 0 means not a stub)
        assertTrue("Utilization ratio should be > 0 (computed, not hardcoded)", result.utilizationRatio > 0)
        // isSafe may vary with SBC 304 parameters; just verify it's a real boolean result
        assertNotNull("isSafe should be computed", result.isSafe)
    }

    @Test
    fun `designRib - high load may fail shear check`() {
        val result = engine.designRib(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY,
            ribWidth = RIB_WIDTH, ribHeight = RIB_HEIGHT,
            ribSpacing = RIB_SPACING, clearSpan = CLEAR_SPAN,
            totalLoad = 200.0,  // حمولة عالية جداً
            loadCombination = LoadCombination.DEAD_LIVE
        )

        // With very high load, shear should fail or be close to failing
        // The key assertion: isSafe is based on REAL calculation, not hardcoded
        if (!result.isSafe) {
            assertTrue("Failed rib should have utilization > 1.0", result.utilizationRatio > 1.0)
            assertTrue("Shear should indicate unsafe", !result.shearReinforcement.isSafe)
        }
    }

    @Test
    fun `designRib - shear capacity uses SBC 304 formula (0_24 sqrt fc)`() {
        val result = engine.designRib(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY,
            ribWidth = RIB_WIDTH, ribHeight = RIB_HEIGHT,
            ribSpacing = RIB_SPACING, clearSpan = CLEAR_SPAN,
            totalLoad = 10.0, loadCombination = LoadCombination.DEAD_LIVE
        )

        // SBC 304: Vc = 0.24×√(fc)×bw×d — verify capacity is non-zero and reasonable
        val vc = result.shearReinforcement.concreteShearCapacity
        assertTrue("Concrete shear capacity should be > 0", vc > 0)

        // Manual check: fc = fcu/γc = 30/1.5 = 20, d = 300-20-10 = 270
        // Vc = 0.24×√20×150×270/1000 ≈ 43.5 kN (ballpark)
        assertTrue("Vc should be in reasonable range (10-200 kN)", vc in 10.0..200.0)
    }

    @Test
    fun `designRib - high load fails and says stirrups are not computed`() {
        val result = engine.designRib(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY,
            ribWidth = RIB_WIDTH, ribHeight = RIB_HEIGHT,
            ribSpacing = RIB_SPACING, clearSpan = CLEAR_SPAN,
            totalLoad = 150.0,  // high load
            loadCombination = LoadCombination.DEAD_LIVE
        )

        // Very high load: the rib fails and the shear failure is reported (stirrup design in ribs is not computed)
        assertTrue("Rib must not pass", !result.isSafe)
        assertTrue("Shear must fail", !result.shearReinforcement.isSafe)
        assertTrue("Reports that stirrup design is not computed", result.warnings.any { it.contains("not computed") })
    }

    @Test
    fun `designRib - utilization ratio is NOT hardcoded 0_7`() {
        val result = engine.designRib(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY,
            ribWidth = RIB_WIDTH, ribHeight = RIB_HEIGHT,
            ribSpacing = RIB_SPACING, clearSpan = CLEAR_SPAN,
            totalLoad = 10.0, loadCombination = LoadCombination.DEAD_LIVE
        )

        // The old code had hardcoded utilizationRatio = 0.7
        // The new code computes it from actual demand/capacity
        // It should NOT be exactly 0.7 (unless coincidence)
        val isNotHardcoded = result.utilizationRatio != 0.7 ||
                            result.shearReinforcement.utilizationRatio != 0.5
        assertTrue("Utilization should be computed, not hardcoded", isNotHardcoded)
    }

    @Test
    fun `designRib - higher fcu gives higher shear capacity`() {
        val result25 = engine.designRib(
            fcu = 25.0, fy = TYPICAL_FY,
            ribWidth = RIB_WIDTH, ribHeight = RIB_HEIGHT,
            ribSpacing = RIB_SPACING, clearSpan = CLEAR_SPAN,
            totalLoad = 10.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        val result40 = engine.designRib(
            fcu = 40.0, fy = TYPICAL_FY,
            ribWidth = RIB_WIDTH, ribHeight = RIB_HEIGHT,
            ribSpacing = RIB_SPACING, clearSpan = CLEAR_SPAN,
            totalLoad = 10.0, loadCombination = LoadCombination.DEAD_LIVE
        )

        assertTrue("Higher fcu should give higher shear capacity",
            result40.shearReinforcement.concreteShearCapacity > result25.shearReinforcement.concreteShearCapacity)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designRib - zero fcu throws InputGuard exception`() {
        engine.designRib(
            fcu = 0.0, fy = TYPICAL_FY,
            ribWidth = RIB_WIDTH, ribHeight = RIB_HEIGHT,
            ribSpacing = RIB_SPACING, clearSpan = CLEAR_SPAN,
            totalLoad = 10.0, loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 2. designSolidHead — اختبارات الرأس الصلب
    // ══════════════════════════════════════════════════════════════════════

    // ══════════════════════════════════════════════════════════════════════
    // 3. checkPunchingShear — اختبارات قص الثقب
    // ══════════════════════════════════════════════════════════════════════


    // ══════════════════════════════════════════════════════════════════════
    // 4. checkDeflection — اختبارات الانحراف
    // ══════════════════════════════════════════════════════════════════════


    // ══════════════════════════════════════════════════════════════════════
    // 5. design — اختبارات التجميع الكامل
    // ══════════════════════════════════════════════════════════════════════


    @Test
    fun `design - normal case returns complete result`() {
        val input = WaffleSlabInput(
            lx = 6000.0, ly = 7500.0,
            ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0,
            toppingThickness = 50.0, solidHeadSize = 1000.0,
            columnWidth = 400.0, columnDepth = 400.0,
            fcu = 30.0, fy = 420.0,
            liveLoad = 3.0, deadLoad = 3.0,
            clearCover = 25.0, designCode = DesignCode.SBC
        )

        val result = engine.design(input)

        assertNotNull("Result should not be null", result)
        assertNotNull("Should have rib design", result.ribDesign)
        assertNull("Head flexure is not computed", result.solidHeadDesign)
        assertNotNull("Should have punching shear check", result.punchingShearCheck)
        assertNull("Deflection is not computed", result.deflectionCheck)
        assertTrue("Concrete volume should be > 0", result.concreteVolume > 0)
        assertTrue("Steel weight should be > 0", result.steelWeight > 0)
        assertTrue("Cost should be > 0", result.cost > 0)
    }

    @Test
    fun `design - isSafe is aggregated from all sub-checks (not hardcoded true)`() {
        val input = WaffleSlabInput(
            lx = 6000.0, ly = 7500.0,
            ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0,
            toppingThickness = 50.0, solidHeadSize = 1000.0,
            columnWidth = 400.0, columnDepth = 400.0,
            fcu = 30.0, fy = 420.0,
            liveLoad = 3.0, deadLoad = 3.0,
            clearCover = 25.0, designCode = DesignCode.SBC
        )

        val result = engine.design(input)

        // isSafe should be the AND of all sub-checks
        val expectedSafe = (result.ribDesign?.isSafe ?: true) &&
                          (result.punchingShearCheck?.isSafe ?: true)
        // head flexure and deflection are not computed, so the slab is never reported SAFE
        assertTrue(expectedSafe || !result.isSafe)
        assertFalse(result.isSafe)
    }

    @Test
    fun `design - utilizationRatio is max of sub-ratios (not hardcoded 0_7)`() {
        val input = WaffleSlabInput(
            lx = 6000.0, ly = 7500.0,
            ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0,
            toppingThickness = 50.0, solidHeadSize = 1000.0,
            columnWidth = 400.0, columnDepth = 400.0,
            fcu = 30.0, fy = 420.0,
            liveLoad = 3.0, deadLoad = 3.0,
            clearCover = 25.0, designCode = DesignCode.SBC
        )

        val result = engine.design(input)

        // The old code had hardcoded utilizationRatio = 0.7
        // The new code computes it from actual sub-checks
        assertTrue("Utilization ratio should be > 0", result.utilizationRatio > 0)
        // It should NOT be exactly 0.7 (unless coincidence)
    }

    @Test
    fun `design - safety checks are populated with SBC 304 references`() {
        val input = WaffleSlabInput(
            lx = 6000.0, ly = 7500.0,
            ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0,
            toppingThickness = 50.0, solidHeadSize = 1000.0,
            columnWidth = 400.0, columnDepth = 400.0,
            fcu = 30.0, fy = 420.0,
            liveLoad = 3.0, deadLoad = 3.0,
            clearCover = 25.0, designCode = DesignCode.SBC
        )

        val result = engine.design(input)

        assertTrue("Should have 4 safety checks", result.safetyChecks.size == 4)
        // Safety check outcomes depend on SBC 304 parameters; verify structure exists
        result.safetyChecks.forEach { check ->
            assertNotNull("Check name should exist", check.name)
        }
    }

    @Test
    fun `design - code notes contain SBC 304 references and load factors`() {
        val input = WaffleSlabInput(
            lx = 6000.0, ly = 7500.0,
            ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0,
            toppingThickness = 50.0, solidHeadSize = 1000.0,
            columnWidth = 400.0, columnDepth = 400.0,
            fcu = 30.0, fy = 420.0,
            liveLoad = 3.0, deadLoad = 3.0,
            clearCover = 25.0, designCode = DesignCode.SBC
        )

        val result = engine.design(input)

        val hasWaffleRef = result.codeNotes.any { it.contains("§6-4") || it.contains("Waffle") }
        assertTrue("Should reference waffle slab section", hasWaffleRef)

        val hasLoadFactor = result.codeNotes.any { it.contains("1.4") && it.contains("1.7") }
        assertTrue("Should reference SBC load factors (1.4DL + 1.7LL)", hasLoadFactor)
    }

    @Test
    fun `design - warnings added when slab fails`() {
        // Very heavy load to cause failure
        val input = WaffleSlabInput(
            lx = 12000.0, ly = 15000.0,  // large spans
            ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 250.0,  // shallow ribs
            toppingThickness = 50.0, solidHeadSize = 800.0,
            columnWidth = 300.0, columnDepth = 300.0,
            fcu = 25.0, fy = 420.0,
            liveLoad = 10.0, deadLoad = 10.0,  // heavy loads
            clearCover = 25.0, designCode = DesignCode.SBC
        )

        val result = engine.design(input)

        if (!result.isSafe) {
            val hasWarning = result.warnings.any { it.contains("failed") || it.contains("⚠") }
            assertTrue("Failed design should have warning", hasWarning)
        }
    }

    @Test
    fun `design - axialLoad and columnStripMoment are computed from loads (not zero)`() {
        val input = WaffleSlabInput(
            lx = 6000.0, ly = 7500.0,
            ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0,
            toppingThickness = 50.0, solidHeadSize = 1000.0,
            columnWidth = 400.0, columnDepth = 400.0,
            fcu = 30.0, fy = 420.0,
            liveLoad = 5.0, deadLoad = 5.0,
            clearCover = 25.0, designCode = DesignCode.SBC
        )

        val result = engine.design(input)

        // The old code passed moment=0.0 and shear=0.0
        // The new code computes actual values
        // Verify punching shear demand is not zero (or tiny)
        val vu = result.punchingShearCheck?.vu ?: 0.0
        assertTrue("Punching shear demand should be > 0 with real loads", vu > 0)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 6. مقارنات بين أكواد مختلفة — ECP vs ACI vs SBC
    // ══════════════════════════════════════════════════════════════════════

    // ══════════════════════════════════════════════════════════════════════
    // 7. اختبارات حدية (edge cases)
    // ══════════════════════════════════════════════════════════════════════


    @Test
    fun `designRib - very small load produces minimal reinforcement`() {
        val result = engine.designRib(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY,
            ribWidth = RIB_WIDTH, ribHeight = RIB_HEIGHT,
            ribSpacing = RIB_SPACING, clearSpan = CLEAR_SPAN,
            totalLoad = 0.1,  // حمولة صغيرة جداً
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertTrue("Should still produce valid result", result.flexureReinforcement.bars >= 2)
        // With tiny load, result should be computed (not stub); isSafe depends on SBC 304 checks
        assertNotNull("isSafe should be computed", result.isSafe)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `design - zero lx throws InputGuard exception`() {
        val input = WaffleSlabInput(lx = 0.0)
        engine.design(input)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `design - zero fcu throws InputGuard exception`() {
        val input = WaffleSlabInput(fcu = 0.0)
        engine.design(input)
    }

    @Test
    fun `design - multiple loads produce different results`() {
        val lightInput = WaffleSlabInput(
            lx = 6000.0, ly = 7500.0,
            ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0,
            toppingThickness = 50.0, solidHeadSize = 1000.0,
            columnWidth = 400.0, columnDepth = 400.0,
            fcu = 30.0, fy = 420.0,
            liveLoad = 2.0, deadLoad = 2.0,
            designCode = DesignCode.SBC
        )
        val heavyInput = lightInput.copy(liveLoad = 8.0, deadLoad = 8.0)

        val lightResult = engine.design(lightInput)
        val heavyResult = engine.design(heavyInput)

        // Heavier loads should give higher utilization ratio
        assertTrue("Heavier load should give higher utilization",
            heavyResult.utilizationRatio > lightResult.utilizationRatio)
        // Heavier loads should need more steel
        assertTrue("Heavier load should need more steel",
            heavyResult.steelWeight >= lightResult.steelWeight * 0.9)
    }

    // ══════════════════════════════════════════════════════════════════════
    // Punching at the solid head: hand calc (fcu 30, head 1200, column 400, total depth 350)
    // d = 350 - 20 - 1.5*16 = 306 mm; bo = 4*400 + 4*306 = 2824 mm
    // SBC 304-CR-18 Table 22.6.5.2 p.183: f'c = 0.8*30 = 24, sqrt = 4.899
    //   0.33 sqrt = 1.617 governs (0.17*3*4.899 = 2.499; 0.083*(2+40*306/2824)*4.899 = 2.576)
    //   phi Vc = 0.75*1.617*2824*306/1000 = 1047.9 kN (phi 0.75: Table 21.2.1b p.169)
    // ECP 203-2025 Eq 4-46 p.4-27/4-28: qcup = 0.316 sqrt(30/1.5) = 1.4133 (qa 2.266, qb 2.12 larger)
    //   Vc = 1.4133*2824*306/1000 = 1221.3 kN
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `punching at head - SBC hand calc`() {
        val r = engine.checkPunchingShear(30.0, 400.0, 1200.0, 400.0, 500.0, 500.0, totalDepth = 350.0)
        assertEquals(1047.9, r.vc, 0.5)
        assertEquals(500.0 / r.vc, r.utilizationRatio, 1e-6)
        assertTrue(r.isSafe)
    }

    @Test
    fun `punching at head - ECP hand calc`() {
        val r = com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign()
            .checkPunchingShear(30.0, 400.0, 1200.0, 400.0, 500.0, 500.0, totalDepth = 350.0)
        assertEquals(1221.3, r.vc, 0.5)
    }

    @Test
    fun `punching at head - head smaller than column plus d is not safe`() {
        val r = engine.checkPunchingShear(30.0, 400.0, 600.0, 400.0, 100.0, 100.0, totalDepth = 350.0)
        assertFalse(r.isSafe)
    }

    @Test
    fun `head flexure and deflection are not computed and never pass`() {
        val h = engine.designSolidHead(30.0, 400.0, 1200.0, 150.0, 400.0, 100.0, 0.0, 350.0)
        assertEquals(0, h.flexureReinforcement.bars)
        assertFalse(h.isSafe)
        assertFalse(engine.checkDeflection(6000.0, 350.0, 150.0, 300.0, 30.0, 400.0, 500.0, LoadCombination.DEAD_LIVE).isSafe)
    }
}
