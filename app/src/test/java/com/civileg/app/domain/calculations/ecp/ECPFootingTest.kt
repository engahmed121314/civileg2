package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for ECPFooting — ECP 203-2020 footing design engine.
 * Covers isolated footing, punching shear, reinforcement,
 * InputGuard validation, and edge cases.
 */
class ECPFootingTest {

    private lateinit var footing: ECPFooting

    @Before
    fun setup() {
        footing = ECPFooting().apply { exposureClass = EcFootingExposure.SECOND }
    }

    // ═══════════════════════════════════════════════════════════════
    // Helpers
    // ═══════════════════════════════════════════════════════════════

    private fun designIsolated(
        fcu: Double = 25.0,
        fy: Double = 360.0,
        colW: Double = 300.0,
        colD: Double = 300.0,
        axial: Double = 800.0,
        mx: Double = 0.0,
        my: Double = 0.0,
        sbc: Double = 200.0,
        depth: Double = 400.0
    ) = footing.designIsolatedFooting(
        fcu, fy, colW, colD, axial, mx, my, sbc, depth,
        LoadCombination.DEAD_LIVE, BoundaryConstraints()
    )

    // ═══════════════════════════════════════════════════════════════
    // 1. Happy path — isolated footing
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `designIsolatedFooting_validInputs_producesResult`() {
        val result = designIsolated()
        assertNotNull(result)
        assertTrue("Required width > 0", result.requiredWidth > 0)
        assertTrue("Required length > 0", result.requiredLength > 0)
        assertTrue("Required thickness > 0", result.requiredThickness > 0)
    }

    @Test
    fun `designIsolatedFooting_soilPressureIsPositive`() {
        val result = designIsolated()
        assertTrue("Soil pressure > 0", result.soilPressure > 0)
    }

    @Test
    fun `designIsolatedFooting_maxSoilPressureExceedsAverage`() {
        val result = designIsolated()
        assertTrue("Max soil pressure >= average", result.maxSoilPressure >= result.soilPressure * 0.95)
    }

    @Test
    fun `designIsolatedFooting_footingDimensionsExceedColumn`() {
        val result = designIsolated()
        assertTrue("Width > column width", result.requiredWidth > 300.0)
        assertTrue("Length > column depth", result.requiredLength > 300.0)
    }

    @Test
    fun `designIsolatedFooting_withMoment_producesResult`() {
        val result = designIsolated(mx = 50.0, my = 30.0)
        assertTrue("Should handle moments", result.requiredWidth > 0)
    }

    @Test
    fun `designIsolatedFooting_highLoad_largerFooting`() {
        val resultLow = designIsolated(axial = 500.0)
        val resultHigh = designIsolated(axial = 2000.0)
        assertTrue("Higher load → larger footing area",
            resultHigh.requiredWidth * resultHigh.requiredLength >= resultLow.requiredWidth * resultLow.requiredLength)
    }

    @Test
    fun `designIsolatedFooting_reinforcementResultIsValid`() {
        val result = designIsolated()
        assertTrue("Reinforcement astProvided > 0", result.reinforcement.astProvided > 0)
    }

    @Test
    fun `designIsolatedFooting_punchingShearCheckIsValid`() {
        val result = designIsolated()
        assertNotNull(result.punchingShearCheck)
    }

    // ═══════════════════════════════════════════════════════════════
    // 2. Punching shear
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `checkPunchingShear_validInputs_producesResult`() {
        val result = footing.checkPunchingShear(
            25.0, 300.0, 300.0, 350.0, 400.0, LoadCombination.DEAD_LIVE
        )
        assertNotNull(result)
        assertTrue("Shear capacity > 0", result.shearCapacity > 0)
    }

    @Test
    fun `checkPunchingShear_lowForce_isSafe`() {
        val result = footing.checkPunchingShear(
            25.0, 300.0, 300.0, 350.0, 200.0, LoadCombination.DEAD_LIVE
        )
        assertTrue("Low punching force should be safe", result.isSafe)
    }

    @Test
    fun `checkPunchingShear_highForce_mayBeUnsafe`() {
        val result = footing.checkPunchingShear(
            25.0, 300.0, 300.0, 350.0, 5000.0, LoadCombination.DEAD_LIVE
        )
        // Very high force should likely fail
        assertNotNull(result)
    }

    @Test
    fun `getPunchingShearCapacity_returnsPositiveValue`() {
        val perimeter = 2.0 * (300.0 + 300.0) // critical perimeter
        val capacity = footing.getPunchingShearCapacity(25.0, perimeter, 350.0)
        assertTrue("Punching capacity > 0", capacity > 0)
    }

    // ═══════════════════════════════════════════════════════════════
    // 3. Footing reinforcement
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `calculateFootingReinforcement_validInputs_producesResult`() {
        val result = footing.calculateFootingReinforcement(
            25.0, 360.0, 1500.0, 1500.0, 350.0, 100.0, FootingDirection.SHORT
        )
        assertTrue("Provided area > 0", result.astProvided > 0)
        assertTrue("Provided >= required", result.astProvided >= result.astRequired * 0.95)
    }

    @Test
    fun `calculateFootingReinforcement min steel follows ECP 203-2025 Eq 4-9 printed p4-100`() {
        // Hand check: fcu=30, fy=400 -> mu_min = max(0.225*sqrt(30)/400, 1.1/400, 0.0015) = 0.003081.
        // At d=542: asMin = 0.003081*1000*542 = 1669.9 mm2/m, governing over the demand
        // (Mu=100 kN.m/m -> K=0.01133, z=535.0, asReq=537.4).
        // Bar walk: 12 -> 15/m (66 mm < 100 min spacing), 14 -> 11/m (90 < 100),
        // 16 -> 9/m, spacing floor(1000/9) = 111 >= 100: selected. Bars/m = ceil(1000/111) = 10.
        val result = ECPFooting().calculateFootingReinforcement(
            fcu = 30.0, fy = 400.0, footingWidth = 1000.0, footingLength = 1000.0,
            effectiveDepth = 542.0, designMoment = 100.0,
            direction = com.civileg.app.domain.calculations.base.FootingDirection.SHORT
        )
        org.junit.Assert.assertEquals(16.0, result.barDiameter, 0.01)
        org.junit.Assert.assertEquals(111.0, result.spacing, 0.01)
        org.junit.Assert.assertEquals(10, result.numberOfBars)
        org.junit.Assert.assertEquals(10 * Math.PI * 16 * 16 / 4.0, result.astProvided, 0.5)
    }


    @Test
    fun `calculateFootingReinforcement_largerMoment_moreSteel`() {
        val low = footing.calculateFootingReinforcement(
            25.0, 360.0, 1500.0, 1500.0, 350.0, 50.0, FootingDirection.SHORT
        )
        val high = footing.calculateFootingReinforcement(
            25.0, 360.0, 1500.0, 1500.0, 350.0, 200.0, FootingDirection.SHORT
        )
        assertTrue("Higher moment → more steel", high.astRequired >= low.astRequired)
    }

    // ═══════════════════════════════════════════════════════════════
    // 4. Code limits
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `getMinFootingThickness_returns300mm`() {
        assertEquals(300.0, footing.getMinFootingThickness(), 0.1)
    }

    @Test
    fun `getMinCover_returnsPositiveValue`() {
        assertTrue("Min cover > 0", footing.getMinCover() > 0)
    }

    // ═══════════════════════════════════════════════════════════════
    // 5. InputGuard validation
    // ═══════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun `designIsolatedFooting_throwsForZeroFcu`() {
        designIsolated(fcu = 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designIsolatedFooting_throwsForNegativeFcu`() {
        designIsolated(fcu = -25.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designIsolatedFooting_throwsForZeroFy`() {
        designIsolated(fy = 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designIsolatedFooting_throwsForZeroColumnWidth`() {
        designIsolated(colW = 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designIsolatedFooting_throwsForZeroColumnDepth`() {
        designIsolated(colD = 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designIsolatedFooting_throwsForZeroAxialLoad`() {
        designIsolated(axial = 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designIsolatedFooting_throwsForZeroSBC`() {
        designIsolated(sbc = 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designIsolatedFooting_throwsForZeroDepth`() {
        designIsolated(depth = 0.0)
    }

    // ═══════════════════════════════════════════════════════════════
    // 6. Combined footing & raft
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `designCombinedFooting_validInputs_producesResult`() {
        val result = footing.designCombinedFooting(
            25.0, 360.0, 600.0, 800.0, 5000.0, 200.0, 500.0,
            LoadCombination.DEAD_LIVE
        )
        assertTrue("Width > 0", result.requiredWidth > 0)
        assertTrue("Length > 0", result.requiredLength > 0)
    }

    @Test
    fun `designRaftFoundation_validInputs_producesResult`() {
        val result = footing.designRaftFoundation(
            25.0, 360.0, 10000.0, 50.0, Pair(500.0, 300.0), 150.0, 600.0
        )
        assertNotNull(result)
    }

    @Test
    fun `designPileCap_validInputs_producesResult`() {
        val result = footing.designPileCap(
            25.0, 360.0, 500.0, 4, 600.0, 1500.0
        )
        assertNotNull(result)
    }

    // ═══════════════════════════════════════════════════════════════
    // 7. Edge cases
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `designIsolatedFooting_highStrengthConcrete_producesResult`() {
        val result = designIsolated(fcu = 50.0)
        assertTrue("Should handle high-strength concrete", result.requiredWidth > 0)
    }

    @Test
    fun `designIsolatedFooting_veryHighSBC_smallerFooting`() {
        val lowSBC = designIsolated(sbc = 150.0)
        val highSBC = designIsolated(sbc = 400.0)
        assertTrue("Higher SBC → smaller footing",
            highSBC.requiredWidth * highSBC.requiredLength <= lowSBC.requiredWidth * lowSBC.requiredLength)
    }

    // The fifth case: a class where Table 4-13 asks for more than Table 2-21's 35 mm foundations row, so the
    // greater-of switches instead of the floor winning. fcu 25, row الرابع gives 45 mm against 35. FIRST, SECOND
    // and THIRD all land on 35 mm because the foundations row governs each of them, so this is the only case in
    // the suite that can fail if the two tables are the wrong way round.
    //
    // Hand figures, same geometry for both, worked end to end (300 x 300 column, 400 mm thick, 1650 x 1800,
    // 800 kN factored, fcu 25, bar 12, interior column):
    //   cover 35 (Table 2-21 governs): d = 400 - 35 - 0.75*12 = 356
    //     b0 = 2(300+300) + 4*356 = 2624; root = sqrt(25/1.5) = 4.0825; ls = (1000/356)^0.25 > 1 so 1
    //     qcup = min(0.8*(4*356/2624 + 0.2)*4.0825 = 2.425, 0.316*(0.5+1)*4.0825 = 1.935,
    //                0.316*4.0825 = 1.290, 1.70) = 1.290 N/mm2
    //     Vc = 1.290*2624*356 = 1205 kN; Vu = 800 - (800/2.97)*0.656^2 = 684.1 kN; util = 0.5677
    //   cover 45 (Table 4-13 governs): d = 400 - 45 - 0.75*12 = 346
    //     b0 = 2(300+300) + 4*346 = 2584; qcup = 1.290 as above (the concrete-only term governs at both depths)
    //     Vc = 1.290*2584*346 = 1153 kN; Vu = 800 - (800/2.97)*0.646^2 = 687.6 kN; util = 0.5962
    // The deeper cover is 10 mm less depth and 52 kN less capacity: that is the cover reaching d and the shear
    // check, not only the printed line.
    @Test
    fun `table 4-13 governs where it asks for more than the foundations row and the cover reaches the check`() {
        val third = ECPFooting().apply { exposureClass = EcFootingExposure.THIRD }
        val fourth = ECPFooting().apply { exposureClass = EcFootingExposure.FOURTH }
        val a = third.designIsolatedFooting(
            25.0, 360.0, 300.0, 300.0, 800.0, 0.0, 0.0, 200.0, 400.0,
            LoadCombination.DEAD_LIVE, BoundaryConstraints()
        )
        val b = fourth.designIsolatedFooting(
            25.0, 360.0, 300.0, 300.0, 800.0, 0.0, 0.0, 200.0, 400.0,
            LoadCombination.DEAD_LIVE, BoundaryConstraints()
        )
        // The two covers and which table won: 35 against 35 leaves the foundations row governing, 45 against 35
        // hands it to Table 4-13.
        val noteThird = a.codeNotes.first { it.startsWith("الغطاء") }
        val noteFourth = b.codeNotes.first { it.startsWith("الغطاء") }
        assertTrue(noteThird.contains("الغطاء 35 مم"))
        assertTrue(noteThird.contains("الحاكم Table 2-21"))
        assertTrue(noteFourth.contains("الغطاء 45 مم"))
        assertTrue(noteFourth.contains("الحاكم Table 4-13"))
        // The utilization each cover produces, against the hand figures above.
        assertEquals(0.5677, a.punchingShearCheck.utilizationRatio, 0.001)
        assertEquals(0.5962, b.punchingShearCheck.utilizationRatio, 0.001)
    }
}
