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
        footing = ECPFooting()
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
        LoadCombination.DEAD_LIVE, BoundaryConstraints(),
        axial / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ECP)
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
    fun `designIsolatedFooting_withMoment_isRefusedUntilAServiceMomentIsAnInput`() {
        // "Should handle moments" asserted a result built on a moment divided by the axial's load factor. That division
        // assumes the moment carries the same dead-to-live mix as the axial, which the input does not say, so the moment is
        // refused instead. The moment becomes designable when the service moment is asked for as its own input.
        val e = assertThrows(IllegalArgumentException::class.java) { designIsolated(mx = 50.0, my = 30.0) }
        assertTrue("the refusal names the moment: ${e.message}", e.message!!.contains("Moments are not supported"))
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

    @Test
    fun `getPunchingShearCapacity carries lambda_s at two metres effective depth`() {
        // ECP 203-2025 Eq 4-46-c: qcup = 0.316 lambda_s sqrt(fcu/gc), lambda_s = (1000/d)^0.25 capped at 1.
        // fcu = 30, gc = 1.5, d = 2000 -> lambda_s = 0.840896, qcup = 1.18838 N/mm2, bo = 9600.
        val fcu = 30.0
        val d = 2000.0
        val bo = 9600.0
        val lambdaS = Math.pow(1000.0 / d, 0.25)
        val expected = 0.316 * lambdaS * Math.sqrt(fcu / 1.5) * bo * d / 1000.0
        val actual = footing.getPunchingShearCapacity(fcu, bo, d)
        assertEquals("Eq 4-46-c with lambda_s at d=$d must give $expected kN, got $actual", expected, actual, 1e-6)
        val withoutLambdaS = 0.316 * Math.sqrt(fcu / 1.5) * bo * d / 1000.0
        assertTrue("lambda_s must bring $withoutLambdaS kN down to $expected kN, got $actual", actual < withoutLambdaS)
    }

    @Test
    fun `getPunchingShearCapacity applies the 1_70 cap at high fcu`() {
        // fcu = 60 -> 0.316 sqrt(40) = 1.99857 > 1.70, so the cap governs at 1.70 N/mm2.
        val fcu = 60.0
        val d = 500.0
        val bo = 3600.0
        val expected = 1.70 * bo * d / 1000.0
        val actual = footing.getPunchingShearCapacity(fcu, bo, d)
        assertEquals("the 1.70 N/mm2 cap must give $expected kN, got $actual", expected, actual, 1e-6)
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
}
