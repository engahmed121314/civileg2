package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import com.civileg.app.domain.calculations.beam.RcDevelopmentLength.BarSurface

/**
 * Comprehensive unit tests for SBCBeam — SBC 304-2018 beam design engine.
 *
 * Covers:
 *  - Flexure: calculateFlexureReinforcement happy path, validation, edge cases
 *  - Shear: calculateShearReinforcement happy path, validation, edge cases
 *  - Deflection: checkDeflection happy path, validation, edge cases
 *  - Doubly reinforced: calculateDoublyReinforcedBeam happy path, validation
 *  - Development length: calculateDevelopmentLength happy path, validation
 *  - Code limits: min/max reinforcement ratios, cover, spacing
 *  - InputGuard: zero/negative/NaN values throw IllegalArgumentException
 *  - Seismic provisions: SBC 304 §18 checks
 */
class SBCBeamTest {

    private lateinit var engine: SBCBeam

    @Before
    fun setup() {
        engine = SBCBeam()
    }

    companion object {
        // Typical Saudi concrete/steel: fcu=30 MPa, fy=420 MPa
        private const val TYPICAL_FCU = 30.0
        private const val TYPICAL_FY = 420.0
        private const val TYPICAL_WIDTH = 300.0
        private const val TYPICAL_DEPTH = 550.0
        private const val TYPICAL_EFF_DEPTH = 500.0
        private const val TYPICAL_MOMENT = 150.0
        private const val TYPICAL_SHEAR = 200.0
    }

    // ══════════════════════════════════════════════════════════════════════
    // 1. Flexure — Happy Path
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `flexure - typical inputs produce valid result`() {
        val result = engine.calculateFlexureReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, totalDepth = TYPICAL_DEPTH,
            designMoment = TYPICAL_MOMENT, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue("Should be safe for typical inputs", result.isSafe)
        assertTrue("Should have positive provided reinforcement", result.astProvided > 0)
        assertTrue("Should have positive required reinforcement", result.astRequired > 0)
        assertTrue("Provided should be >= required", result.astProvided >= result.astRequired * 0.95)
        assertTrue("Utilization should be positive", result.utilizationRatio > 0)
        assertTrue("Bar diameter should be positive", result.barDiameter > 0)
        assertTrue("Number of bars should be >= 2", result.numberOfBars >= 2)
    }

    @Test
    fun `flexure - result has code notes`() {
        val result = engine.calculateFlexureReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, totalDepth = TYPICAL_DEPTH,
            designMoment = TYPICAL_MOMENT, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue("Should have code notes", result.codeNotes.isNotEmpty())
    }

    @Test
    fun `flexure - high moment still produces reinforcement`() {
        val result = engine.calculateFlexureReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, totalDepth = TYPICAL_DEPTH,
            designMoment = 500.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue("Should have positive reinforcement", result.astProvided > 0)
    }

    @Test
    fun `flexure - small moment applies minimum reinforcement`() {
        val result = engine.calculateFlexureReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, totalDepth = TYPICAL_DEPTH,
            designMoment = 10.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue("Should have positive reinforcement", result.astProvided > 0)
    }

    @Test
    fun `flexure - zero design moment produces minimum steel`() {
        val result = engine.calculateFlexureReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, totalDepth = TYPICAL_DEPTH,
            designMoment = 0.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue("Should have minimum reinforcement", result.astProvided > 0)
    }

    @Test
    fun `flexure - different concrete grades produce different results`() {
        val result25 = engine.calculateFlexureReinforcement(
            fcu = 25.0, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, totalDepth = TYPICAL_DEPTH,
            designMoment = TYPICAL_MOMENT, loadCombination = LoadCombination.DEAD_LIVE
        )
        val result40 = engine.calculateFlexureReinforcement(
            fcu = 40.0, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, totalDepth = TYPICAL_DEPTH,
            designMoment = TYPICAL_MOMENT, loadCombination = LoadCombination.DEAD_LIVE
        )
        // Higher fcu should generally require less steel (though minimum steel may apply)
        assertTrue("Both should produce valid results", result25.astProvided > 0 && result40.astProvided > 0)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 2. Flexure — Seismic Provisions (SBC 304 §18)
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `flexure - seismic load combination adds seismic notes`() {
        val result = engine.calculateFlexureReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, totalDepth = TYPICAL_DEPTH,
            designMoment = TYPICAL_MOMENT,
            loadCombination = LoadCombination.DEAD_LIVE_EARTHQUAKE
        )
        val hasSeismicNote = result.codeNotes.any { it.contains("18") || it.contains("زلزال") || it.contains("Seismic") }
        assertTrue("Should have seismic zone notes", hasSeismicNote)
    }

    @Test
    fun `flexure - width below the clause 18-6-2-1(b) minimum triggers the width warning`() {
        // SBC 304-CR-18 18.6.2.1(b): bw at least the lesser of 0.3h and 250 mm. At h 550 the clause limit is
        // 0.3 x 550 = 165 mm, so 150 mm is below it and the warning must fire.
        val result = engine.calculateFlexureReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = 150.0,
            effectiveDepth = TYPICAL_EFF_DEPTH, totalDepth = TYPICAL_DEPTH,
            designMoment = TYPICAL_MOMENT,
            loadCombination = LoadCombination.DEAD_LIVE_EARTHQUAKE
        )
        val widthWarnings = result.warnings.filter { it.contains("18.6.2.1(b)") }
        assertTrue("A 150 mm beam at h 550 is below the 165 mm clause minimum and must warn", widthWarnings.isNotEmpty())
        assertTrue(
            "The warning names both limits: the 165 mm of 0.3h and the 250 mm of the clause",
            widthWarnings.first().contains("165") && widthWarnings.first().contains("250")
        )
    }

    @Test
    fun `flexure - width above the clause 18-6-2-1(b) minimum does not warn`() {
        // The same beam at 200 mm: above 0.3h = 165 mm, so the clause is satisfied and there is nothing to report.
        // This is the case the old flat-250 reading flagged, and the reason this test moved with the clause.
        val result = engine.calculateFlexureReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = 200.0,
            effectiveDepth = TYPICAL_EFF_DEPTH, totalDepth = TYPICAL_DEPTH,
            designMoment = TYPICAL_MOMENT,
            loadCombination = LoadCombination.DEAD_LIVE_EARTHQUAKE
        )
        assertFalse(
            "200 mm at h 550 exceeds 0.3h = 165 mm and must not warn",
            result.warnings.any { it.contains("18.6.2.1(b)") }
        )
    }

    @Test
    fun `minimum reinforcement reads both terms and crosses over where they are equal`() {
        // SBC 304-CR-18 9.6.1.2: rho_min = max(0.25 sqrt(f'c)/fy, 1.4/fy), required at any section by 18.6.3.1.
        // The terms are equal where 0.25 sqrt(f'c) = 1.4, i.e. f'c = 31.36 MPa (fcu 39.2), and that value at fy 420
        // is 1.4/420 = 0.0033333.
        assertEquals(1.4 / 420.0, SBCBeam.rhoMinFcPrime(31.36, 420.0), 1e-12)
        // Below the crossover the 1.4/fy term governs: f'c 24 (fcu 30) gives 0.0033333, not 0.25 sqrt(24)/420 = 0.0029155
        assertEquals(1.4 / 420.0, SBCBeam.rhoMinFcPrime(24.0, 420.0), 1e-12)
        // Above it the 0.25 sqrt(f'c)/fy term governs: f'c 36 (fcu 45) gives 0.25 x 6 / 420 = 0.0035714
        assertEquals(0.25 * 6.0 / 420.0, SBCBeam.rhoMinFcPrime(36.0, 420.0), 1e-12)
        // Table 9.6.3.3: Av,min/s = greater of 0.062 sqrt(f'c) bw/fyt and 0.35 bw/fyt, equal at f'c = 31.87 (fcu 39.8).
        // At f'c 20, bw 250, fyt 420 the 0.35 term governs: 0.35 x 250/420 = 0.2083333, against
        // 0.062 x 4.47214 x 250/420 = 0.1650047.
        assertEquals(0.35 * 250.0 / 420.0, SBCBeam.avMinPerSpacing(20.0, 420.0, 250.0), 1e-12)
        // At f'c 36 the 0.062 term governs: 0.062 x 6 x 250/420 = 0.2214286, against 0.35 x 250/420 = 0.2083333
        assertEquals(0.062 * 6.0 * 250.0 / 420.0, SBCBeam.avMinPerSpacing(36.0, 420.0, 250.0), 1e-12)
    }

    @Test
    fun `Vc sqrt f'c is capped at 8_3 MPa unless the member has minimum web reinforcement`() {
        // SBC 304-CR-18 22.5.3.1 caps the sqrt(f'c) used in Vc at 8.3 MPa unless 22.5.3.2 allows it, and
        // 22.5.3.2 allows it for a beam having minimum web reinforcement to 9.6.3.3. At fcu 90, f'c = 72 and
        // sqrt(f'c) = 8.4853, so the two members differ by 2.2 percent in Vc.
        // With minimum web reinforcement (a 250 wide beam at Av 1571 against Av,min 313 mm2/m) the real value holds.
        assertEquals(sqrt(72.0), SBCBeam.sqrtFcForVc(72.0, 1571.0, 313.2), 1e-12)
        // Without it (a 400 wide beam at Av 378 against Av,min 501 mm2/m) the 8.3 MPa cap applies.
        assertEquals(8.3, SBCBeam.sqrtFcForVc(72.0, 378.0, 501.0), 1e-12)
        // The cap binds only above f'c 68.9 (fcu 86.1): at fcu 60, f'c 48, sqrt(f'c) = 6.9282 either way.
        assertEquals(sqrt(48.0), SBCBeam.sqrtFcForVc(48.0, 0.0, 1e9), 1e-12)
        assertEquals(sqrt(48.0), SBCBeam.sqrtFcForVc(48.0, 1e6, 0.0), 1e-12)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 3. Shear — Happy Path
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `shear - typical inputs produce valid result`() {
        val result = engine.calculateShearReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, designShear = TYPICAL_SHEAR,
            axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue("Concrete shear capacity should be positive", result.concreteShearCapacity > 0)
        assertTrue("Stirrup spacing should be positive", result.stirrupSpacing > 0)
        assertTrue("Stirrup diameter should be positive", result.stirrupDiameter > 0)
    }

    @Test
    fun `shear - low shear force may be safe without stirrups`() {
        val result = engine.calculateShearReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, designShear = 10.0,
            axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue("Should be safe for low shear", result.isSafe)
    }

    @Test
    fun `shear - axial load increases concrete shear capacity`() {
        val resultNoAxial = engine.calculateShearReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, designShear = TYPICAL_SHEAR,
            axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        val resultWithAxial = engine.calculateShearReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, designShear = TYPICAL_SHEAR,
            axialLoad = 500.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue("Axial load should increase shear capacity",
            resultWithAxial.concreteShearCapacity >= resultNoAxial.concreteShearCapacity)
    }

    @Test
    fun `shear - result has code notes`() {
        val result = engine.calculateShearReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, designShear = TYPICAL_SHEAR,
            axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue("Should have code notes", result.codeNotes.isNotEmpty())
    }

    // ══════════════════════════════════════════════════════════════════════
    // 4. Deflection — Happy Path
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `deflection - simply supported beam produces valid result`() {
        val result = engine.checkDeflection(
            span = 6.0, totalDepth = 500.0, reinforcementRatio = 0.01,
            supportCondition = SupportCondition.SIMPLY_SUPPORTED
        )
        assertNotNull(result)
        // 9.3.1.1.1 multiplies the Table 9.3.1.1 minimum DEPTH by (0.4 + fy/700), so the allowed l/h is
        // 16 / (0.4 + 360/700) = 17.500; ratio = 12 / 17.500 = 0.6857142857 (engine default fy 360).
        assertEquals("ratio = (6000/500) / (16 / (0.4 + fy/700)), fy 360", 0.6857142857142857, result.ratio, 1e-9)
    }

    @Test
    fun `deflection - continuous beam has higher allowable ratio`() {
        val ssResult = engine.checkDeflection(
            span = 6.0, totalDepth = 500.0, reinforcementRatio = 0.01,
            supportCondition = SupportCondition.SIMPLY_SUPPORTED
        )
        val contResult = engine.checkDeflection(
            span = 6.0, totalDepth = 500.0, reinforcementRatio = 0.01,
            supportCondition = SupportCondition.CONTINUOUS
        )
        // Continuous beams have higher L/d ratio → more likely to pass
        assertTrue("Continuous ratio is lower", contResult.ratio < ssResult.ratio)
    }

    @Test
    fun `deflection - Table 9-3-1-1 limit scales with 0_4 + fy over 700 (9-3-1-1-1)`() {
        // span 6.0 m, h 500: actual l/h = 12; simply supported limit 16 / (0.4 + fy/700)
        fun ratio(fy: Double) = engine.checkDeflection(6.0, 500.0, 0.01, SupportCondition.SIMPLY_SUPPORTED, fy).ratio
        assertEquals(12.0 / 16.0, ratio(420.0), 1e-9)                    // factor 1.000
        assertEquals(12.0 * 0.8 / 16.0, ratio(280.0), 1e-9)              // 0.600, factor 0.800
        assertEquals(12.0 * (0.4 + 500.0 / 700.0) / 16.0, ratio(500.0), 1e-9) // 0.8357, factor 1.1143
    }

    @Test
    fun `deflection - deep beam should be safe`() {
        val result = engine.checkDeflection(
            span = 3.0, totalDepth = 600.0, reinforcementRatio = 0.01,
            supportCondition = SupportCondition.SIMPLY_SUPPORTED
        )
        assertTrue("Deep beam should pass deflection check", result.isSafe)
    }

    @Test
    fun `deflection - shallow beam may fail`() {
        val result = engine.checkDeflection(
            span = 10.0, totalDepth = 200.0, reinforcementRatio = 0.01,
            supportCondition = SupportCondition.SIMPLY_SUPPORTED
        )
        // Shallow beam with long span may not pass
        assertNotNull(result)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 5. Doubly Reinforced Beam
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `doubly reinforced - moderate moment may not need compression steel`() {
        val result = engine.calculateDoublyReinforcedBeam(
            designMoment = 200.0, width = TYPICAL_WIDTH, depth = TYPICAL_DEPTH,
            fcu = TYPICAL_FCU, fy = TYPICAL_FY
        )
        assertTrue("Should have tension steel", result.tensionSteelArea > 0)
        assertTrue("Should have code notes", result.codeNotes.isNotEmpty())
    }

    @Test
    fun `doubly reinforced - high moment may need compression steel`() {
        val result = engine.calculateDoublyReinforcedBeam(
            designMoment = 600.0, width = TYPICAL_WIDTH, depth = 700.0,
            fcu = TYPICAL_FCU, fy = TYPICAL_FY
        )
        assertTrue("Should have tension steel", result.tensionSteelArea > 0)
        // Whether compression steel is needed depends on the specific numbers
    }

    @Test
    fun `doubly reinforced - result has valid utilization ratio`() {
        val result = engine.calculateDoublyReinforcedBeam(
            designMoment = 300.0, width = TYPICAL_WIDTH, depth = TYPICAL_DEPTH,
            fcu = TYPICAL_FCU, fy = TYPICAL_FY
        )
        assertTrue("Utilization ratio should be positive", result.utilizationRatio > 0)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 6. Development Length
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `development length - typical inputs produce valid result`() {
        val ld = engine.calculateDevelopmentLength(
            barDiameter = 20.0, fy = TYPICAL_FY, fcu = TYPICAL_FCU,
            barLocation = BarLocation.BOTTOM, coating = CoatingType.UNCOATED,
            barSurface = BarSurface.DEFORMED
        )
        assertTrue("Development length should be positive", ld > 0)
        assertTrue("Should be at least 300mm per SBC 304 §12.2.1", ld >= 300.0)
    }

    @Test
    fun `development length - top bars are longer than bottom bars`() {
        val ldBottom = engine.calculateDevelopmentLength(
            barDiameter = 20.0, fy = TYPICAL_FY, fcu = TYPICAL_FCU,
            barLocation = BarLocation.BOTTOM, coating = CoatingType.UNCOATED,
            barSurface = BarSurface.DEFORMED
        )
        val ldTop = engine.calculateDevelopmentLength(
            barDiameter = 20.0, fy = TYPICAL_FY, fcu = TYPICAL_FCU,
            barLocation = BarLocation.TOP, coating = CoatingType.UNCOATED,
            barSurface = BarSurface.DEFORMED
        )
        assertTrue("Top bar Ld should be >= bottom bar Ld", ldTop >= ldBottom)
    }

    @Test
    fun `development length - epoxy coated bars have longer Ld`() {
        val ldUncoated = engine.calculateDevelopmentLength(
            barDiameter = 20.0, fy = TYPICAL_FY, fcu = TYPICAL_FCU,
            barLocation = BarLocation.BOTTOM, coating = CoatingType.UNCOATED,
            barSurface = BarSurface.DEFORMED
        )
        val ldEpoxy = engine.calculateDevelopmentLength(
            barDiameter = 20.0, fy = TYPICAL_FY, fcu = TYPICAL_FCU,
            barLocation = BarLocation.BOTTOM, coating = CoatingType.EPOXY_COATED,
            barSurface = BarSurface.DEFORMED
        )
        assertTrue("Epoxy coated bars should have longer Ld", ldEpoxy >= ldUncoated)
    }

    @Test
    fun `development length - larger bar diameter increases Ld`() {
        val ld16 = engine.calculateDevelopmentLength(
            barDiameter = 16.0, fy = TYPICAL_FY, fcu = TYPICAL_FCU,
            barLocation = BarLocation.BOTTOM, coating = CoatingType.UNCOATED,
            barSurface = BarSurface.DEFORMED
        )
        val ld25 = engine.calculateDevelopmentLength(
            barDiameter = 25.0, fy = TYPICAL_FY, fcu = TYPICAL_FCU,
            barLocation = BarLocation.BOTTOM, coating = CoatingType.UNCOATED,
            barSurface = BarSurface.DEFORMED
        )
        assertTrue("Larger bar should have longer Ld", ld25 > ld16)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 7. Code Limits
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `min reinforcement ratio is positive`() {
        assertTrue("Min ratio should be positive", engine.getMinReinforcementRatio() > 0)
    }

    @Test
    fun `max reinforcement ratio is greater than min`() {
        assertTrue("Max > Min", engine.getMaxReinforcementRatio() > engine.getMinReinforcementRatio())
    }

    @Test
    fun `min cover is SBC-specific (50mm for corrosive)`() {
        assertEquals("SBC cover should be 50mm for corrosive environment", 50.0, engine.getMinCover(), 0.1)
    }

    @Test
    fun `max shear spacing is 600mm per SBC 304`() {
        assertEquals("Max shear spacing should be 600mm", 600.0, engine.getMaxShearSpacing(), 0.1)
    }

    @Test
    fun `min shear reinforcement ratio is positive`() {
        assertTrue("Min shear ratio should be positive", engine.getMinShearReinforcementRatio() > 0)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 8. InputGuard Validation — Flexure
    // ══════════════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun `flexure - zero fcu throws`() {
        engine.calculateFlexureReinforcement(
            fcu = 0.0, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, totalDepth = TYPICAL_DEPTH,
            designMoment = TYPICAL_MOMENT, loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `flexure - negative fy throws`() {
        engine.calculateFlexureReinforcement(
            fcu = TYPICAL_FCU, fy = -420.0, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, totalDepth = TYPICAL_DEPTH,
            designMoment = TYPICAL_MOMENT, loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `flexure - zero width throws`() {
        engine.calculateFlexureReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = 0.0,
            effectiveDepth = TYPICAL_EFF_DEPTH, totalDepth = TYPICAL_DEPTH,
            designMoment = TYPICAL_MOMENT, loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `flexure - zero effectiveDepth throws`() {
        engine.calculateFlexureReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = 0.0, totalDepth = TYPICAL_DEPTH,
            designMoment = TYPICAL_MOMENT, loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `flexure - negative designMoment throws`() {
        engine.calculateFlexureReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, totalDepth = TYPICAL_DEPTH,
            designMoment = -100.0, loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 9. InputGuard Validation — Shear
    // ══════════════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun `shear - zero fcu throws`() {
        engine.calculateShearReinforcement(
            fcu = 0.0, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, designShear = TYPICAL_SHEAR,
            axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `shear - zero fy throws`() {
        engine.calculateShearReinforcement(
            fcu = TYPICAL_FCU, fy = 0.0, width = TYPICAL_WIDTH,
            effectiveDepth = TYPICAL_EFF_DEPTH, designShear = TYPICAL_SHEAR,
            axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `shear - negative effectiveDepth throws`() {
        engine.calculateShearReinforcement(
            fcu = TYPICAL_FCU, fy = TYPICAL_FY, width = TYPICAL_WIDTH,
            effectiveDepth = -500.0, designShear = TYPICAL_SHEAR,
            axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 10. InputGuard Validation — Deflection
    // ══════════════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun `deflection - zero span throws`() {
        engine.checkDeflection(
            span = 0.0, totalDepth = 500.0, reinforcementRatio = 0.01,
            supportCondition = SupportCondition.SIMPLY_SUPPORTED
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `deflection - zero totalDepth throws`() {
        engine.checkDeflection(
            span = 6.0, totalDepth = 0.0, reinforcementRatio = 0.01,
            supportCondition = SupportCondition.SIMPLY_SUPPORTED
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 11. InputGuard Validation — Development Length
    // ══════════════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun `development length - zero barDiameter throws`() {
        engine.calculateDevelopmentLength(
            barDiameter = 0.0, fy = TYPICAL_FY, fcu = TYPICAL_FCU,
            barLocation = BarLocation.BOTTOM, coating = CoatingType.UNCOATED,
            barSurface = BarSurface.DEFORMED
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `development length - zero fcu throws`() {
        engine.calculateDevelopmentLength(
            barDiameter = 20.0, fy = TYPICAL_FY, fcu = 0.0,
            barLocation = BarLocation.BOTTOM, coating = CoatingType.UNCOATED,
            barSurface = BarSurface.DEFORMED
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 12. InputGuard Validation — Doubly Reinforced
    // ══════════════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun `doubly reinforced - zero designMoment throws`() {
        engine.calculateDoublyReinforcedBeam(
            designMoment = 0.0, width = TYPICAL_WIDTH, depth = TYPICAL_DEPTH,
            fcu = TYPICAL_FCU, fy = TYPICAL_FY
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `doubly reinforced - negative fcu throws`() {
        engine.calculateDoublyReinforcedBeam(
            designMoment = 200.0, width = TYPICAL_WIDTH, depth = TYPICAL_DEPTH,
            fcu = -30.0, fy = TYPICAL_FY
        )
    }
    // ══════════════════════════════════════════════════════════════════════
    // 18.6.4.4 — hoop spacing inside a confinement zone
    // ══════════════════════════════════════════════════════════════════════
    // SBC 304-CR-18 18.6.4.4, printed page 136: spacing of the hoops shall not exceed the least of (a) d/4,
    // (b) six times the diameter of the smallest primary flexural bar, (c) 150 mm. The app keeps 100 mm in
    // place of (c), which is stricter.

    @Test fun `hoop spacing limit - 18_6_4_4 takes six bar diameters below the app's 100 cap`() {
        // d 532: d/4 = 133, so neither the depth term nor the 100 cap governs at 12 or 16 mm bars.
        assertEquals(72.0, SBCBeam.hoopSpacingLimit(532.0, 12.0), 1e-9)
        assertEquals(96.0, SBCBeam.hoopSpacingLimit(532.0, 16.0), 1e-9)
        // 6 x 20 = 120 and 6 x 25 = 150 are both above the app's 100, so the cap governs there.
        assertEquals(100.0, SBCBeam.hoopSpacingLimit(532.0, 20.0), 1e-9)
        assertEquals(100.0, SBCBeam.hoopSpacingLimit(532.0, 25.0), 1e-9)
    }

    @Test fun `hoop spacing limit - d over 4 governs only where it is below six bar diameters`() {
        // d 360: d/4 = 90. With 25 mm bars 6db = 150, so the depth term governs at 90; with 12 mm bars
        // 6db = 72 and the bar term governs instead, which is the point of the third term.
        assertEquals(90.0, SBCBeam.hoopSpacingLimit(360.0, 25.0), 1e-9)
        assertEquals(72.0, SBCBeam.hoopSpacingLimit(360.0, 12.0), 1e-9)
    }

    @Test fun `hoop spacing limit - no diameter leaves the 6db term out`() {
        assertEquals(100.0, SBCBeam.hoopSpacingLimit(532.0, 0.0), 1e-9)
    }

    @Test fun `shear - a seismic beam with 12 mm flexural bars is hooped at 6db, not 100`() {
        // The page reaches this through designBeam, which passes the flexural bar diameter. At d 532 with a
        // small shear the stirrup steel alone would allow d/2 = 266, so 18.6.4.4 governs: 6 x 12.
        val r = engine.calculateShearReinforcement(
            TYPICAL_FCU, TYPICAL_FY, TYPICAL_WIDTH, 532.0, 40.0, 0.0,
            LoadCombination.DEAD_LIVE_EARTHQUAKE, grossAreaMm2 = TYPICAL_WIDTH * 600.0,
            smallestFlexuralBarDiaMm = 12.0
        )
        assertEquals(72.0, r.stirrupSpacing, 1e-9)
    }

    @Test fun `shear - a seismic beam with no diameter keeps the 100 cap instead of guessing`() {
        val r = engine.calculateShearReinforcement(
            TYPICAL_FCU, TYPICAL_FY, TYPICAL_WIDTH, 532.0, 40.0, 0.0,
            LoadCombination.DEAD_LIVE_EARTHQUAKE, grossAreaMm2 = TYPICAL_WIDTH * 600.0
        )
        assertEquals(100.0, r.stirrupSpacing, 1e-9)
    }

    @Test fun `shear - the same beam outside a seismic combination is unchanged at d over 2`() {
        val r = engine.calculateShearReinforcement(
            TYPICAL_FCU, TYPICAL_FY, TYPICAL_WIDTH, 532.0, 40.0, 0.0,
            LoadCombination.DEAD_LIVE, grossAreaMm2 = TYPICAL_WIDTH * 600.0,
            smallestFlexuralBarDiaMm = 12.0
        )
        assertEquals(266.0, r.stirrupSpacing, 1e-9)
    }


    @Test fun `shear - above the Vs threshold the spacing comes from the d over 4 row`() {
        // b 300, d 480, fcu 30 (f'c 24, sqrt 4.899): Vc = 0.17 x 4.899 x 300 x 480 = 119.9 kN, so
        // phi Vc = 89.9 kN, and 0.33 sqrt(f'c) bw d = 232.8 kN. Vu 280 kN gives
        // Vs = (280 - 89.9)/0.75 = 253.4 kN, above the threshold, so row 2 of Table 9.7.6.2.2 applies:
        // the lesser of d/4 = 120 and 300, which is 120. The steel alone allows
        // 157.1 x 1000 / (253.4e3 / (420 x 480) x 1000) = 125 mm, so the row governs, and the flat 600
        // the getter returns cannot widen it.
        val r = engine.calculateShearReinforcement(
            TYPICAL_FCU, TYPICAL_FY, TYPICAL_WIDTH, 480.0, 280.0, 0.0,
            LoadCombination.DEAD_LIVE, grossAreaMm2 = TYPICAL_WIDTH * 550.0
        )
        assertEquals(120.0, r.stirrupSpacing, 1e-9)
    }
}

/**
 * SBC 304-CR-2018 25.4.2.1 (printed p.202): ld = greater of the Table 25.4.2.2 value (with the Table 25.4.2.4 factors) and 300 mm.
 * Table 25.4.2.2 (printed p.212): ld = fy psi_t psi_e / (divisor lambda sqrt(f'c)) x db; divisor 2.1 (Dia 20 and smaller) or 1.7 (Dia 22 and
 * larger) when clear spacing/cover/stirrup conditions are met, 1.4 or 1.1 for "Other cases". Table 25.4.2.4 (printed p.213): psi_t 1.3 top bars
 * (more than 300 mm of fresh concrete below), psi_e epoxy 1.5 (cover < 3db or spacing < 6db) else 1.2, galvanized 1.0 like uncoated, psi_t x psi_e <= 1.7.
 * App choices, not clauses: (1) the engine passes no spacing or cover, so it takes the conservative "Other cases" column (commit 4c408625);
 * the old test encoded the first column. (2) f'c = 0.8 x fcu: SBC Chapter 25 gives no cube conversion. (3) psi_e = 1.5 for epoxy because there
 * is no layout to test the cover and spacing conditions. (4) The 25.4.10.1 As,required/As,provided reduction is deliberately not applied.
 * Common inputs: fcu 25 -> f'c = 20, sqrt = 4.47214 (<= 8.3 MPa, 25.4.1.4); fy 420; result rounded up to the next 25 mm by the engine.
 */
class SBCBeamDevelopmentLengthTableTest {
    private val engine = SBCBeam()
    private fun ld(db: Double, loc: BarLocation, coat: CoatingType) =
        engine.calculateDevelopmentLength(db, 420.0, 25.0, loc, coat, BarSurface.DEFORMED)

    @Test fun `Dia 20 uses the 1_4 divisor`() {
        // Table 25.4.2.2, Dia 20, Other cases: 420 / (1.4 x 4.47214) x 20 = 1341.6 -> 1350 (the old first-row test value was 420 / (2.1 x 4.47214) x 20 = 894.4 -> 900)
        assertEquals(1350.0, ld(20.0, BarLocation.BOTTOM, CoatingType.UNCOATED), 1e-9)
    }
    @Test fun `Dia 25 uses the 1_1 divisor (Dia 22 and larger)`() {
        // Table 25.4.2.2, Dia 22 and larger, Other cases (Dia 25 here; the boundary is 20/22): 420 / (1.1 x 4.47214) x 25 = 2134.6 -> 2150 (the old first-row test value was 420 / (1.7 x 4.47214) x 25 = 1381.1 -> 1400)
        assertEquals(2150.0, ld(25.0, BarLocation.BOTTOM, CoatingType.UNCOATED), 1e-9)
    }
    @Test fun `top bar psi_t 1_3 and epoxy psi_e 1_5`() {
        // Table 25.4.2.4: psi_t 1.3 (top); psi_e 1.5 (epoxy, layout unknown so the cover/spacing condition is assumed to apply)
        assertEquals(1750.0, ld(20.0, BarLocation.TOP, CoatingType.UNCOATED), 1e-9)       // 1341.6 x 1.3 = 1744.1
        assertEquals(2025.0, ld(20.0, BarLocation.BOTTOM, CoatingType.EPOXY_COATED), 1e-9) // 1341.6 x 1.5 = 2012.4
    }
    @Test fun `galvanized is treated as uncoated with no extra factor`() {
        // Table 25.4.2.4: zinc-coated (galvanized) psi_e = 1.0, same as uncoated
        assertEquals(1350.0, ld(20.0, BarLocation.BOTTOM, CoatingType.GALVANIZED), 1e-9)
    }
    @Test fun `psi_t x psi_e product is capped at 1_7`() {
        // Table 25.4.2.4: 1.3 x 1.5 = 1.95 > 1.7, so the cap binds: 420 x 1.7 / (1.4 x 4.47214) x 20 = 2280.7 -> 2300 (uncapped it would be 2613)
        assertEquals(2300.0, ld(20.0, BarLocation.TOP, CoatingType.EPOXY_COATED), 1e-9)
    }

    @Test
    fun `doubly reinforced - compression steel stress follows strain compatibility`() {
        // b 300, h 500 (d = 440), d' = 100, fcu 25 (f'c 20, beta1 0.85), fy 420, Mu 500 kN.m.
        // rho_bal = 0.85 x 0.85 x 20/420 x 0.003/0.0051 = 0.020238, Rn_bal = 6.375 MPa, Rn = 500e6/(0.9 x 300 x 440^2) = 9.565 MPa.
        // c = 0.003/0.0051 x 440 = 258.8 mm; fs' = 600 x (258.8 - 100)/258.8 = 368.2 MPa < fy.
        // As' = (9.565 - 6.375) x 300 x 440^2 / ((368.2 - 17) x 340) = 1551.9 mm2 (was 1297.6 with fs' = fy).
        val r = engine.calculateDoublyReinforcedBeam(500.0, 300.0, 500.0, 25.0, 420.0, 16.0, 100.0)
        assertTrue(r.needsCompressionSteel)
        assertEquals(1551.9, r.compressionSteelArea, 1.0)
        // tension steel: As1 + As'(fs' - 0.85 f'c)/fy = 2671.4 + 1297.6 = 3969.0 mm2 (as selected bars, at least this)
        assertTrue(r.tensionSteelArea >= 3969.0 - 1.0)
    }
}
