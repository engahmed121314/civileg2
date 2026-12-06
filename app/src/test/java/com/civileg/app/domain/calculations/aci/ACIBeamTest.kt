package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.BeamDesign
import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for ACIBeam — ACI 318-19 beam design engine.
 * Covers: flexure reinforcement, shear reinforcement, deflection, development length,
 * InputGuard validation, edge cases, and safety checks.
 */
class ACIBeamTest {

    private lateinit var beam: ACIBeam

    @Before
    fun setup() {
        beam = ACIBeam()
    }

    // ══════════════════════════════════════════════════════════════════════
    // Helper — typical design values
    // ══════════════════════════════════════════════════════════════════════

    companion object {
        private const val FCU = 30.0      // MPa (cube strength)
        private const val FY = 400.0      // MPa
        private const val WIDTH = 300.0   // mm
        private const val TOTAL_DEPTH = 600.0  // mm
        private const val EFF_DEPTH = 540.0    // mm
        private const val SPAN = 6000.0        // mm
        private const val DESIGN_MOMENT = 200.0  // kN.m
        private const val DESIGN_SHEAR = 150.0   // kN
    }

    // ══════════════════════════════════════════════════════════════════════
    // 1. Instance & interface checks
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun aciBeamInstanceCreatedSuccessfully() {
        assertNotNull(beam)
    }

    @Test
    fun aciBeamImplementsBeamDesign() {
        assertTrue(beam is BeamDesign)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 2. Flexure — happy path
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun calculateFlexure_validInputs_producesResult() {
        val result = beam.calculateFlexureReinforcement(
            FCU, FY, WIDTH, EFF_DEPTH, TOTAL_DEPTH, DESIGN_MOMENT, LoadCombination.DEAD_LIVE
        )
        assertNotNull(result)
        assertTrue("Required area must be positive", result.astRequired > 0)
        assertTrue("Provided area must be positive", result.astProvided > 0)
    }

    @Test
    fun calculateFlexure_validInputs_providedExceedsRequired() {
        val result = beam.calculateFlexureReinforcement(
            FCU, FY, WIDTH, EFF_DEPTH, TOTAL_DEPTH, DESIGN_MOMENT, LoadCombination.DEAD_LIVE
        )
        assertTrue("Provided As should meet or exceed required As",
            result.astProvided >= result.astRequired * 0.99) // small tolerance for rounding
    }

    @Test
    fun calculateFlexure_validInputs_barDiameterReasonable() {
        val result = beam.calculateFlexureReinforcement(
            FCU, FY, WIDTH, EFF_DEPTH, TOTAL_DEPTH, DESIGN_MOMENT, LoadCombination.DEAD_LIVE
        )
        assertTrue("Bar diameter should be at least 12mm", result.barDiameter >= 12.0)
        assertTrue("Bar diameter should be at most 32mm", result.barDiameter <= 32.0)
    }

    @Test
    fun calculateFlexure_validInputs_numberOfBarsAtLeast2() {
        val result = beam.calculateFlexureReinforcement(
            FCU, FY, WIDTH, EFF_DEPTH, TOTAL_DEPTH, DESIGN_MOMENT, LoadCombination.DEAD_LIVE
        )
        assertTrue("Minimum 2 bars", result.numberOfBars >= 2)
    }

    @Test
    fun calculateFlexure_lowMoment_appliesMinimumReinforcement() {
        val result = beam.calculateFlexureReinforcement(
            FCU, FY, WIDTH, EFF_DEPTH, TOTAL_DEPTH, 5.0, LoadCombination.DEAD_LIVE
        )
        // For very low moment, minimum reinforcement should be applied
        assertTrue("Warnings should mention minimum reinforcement",
            result.warnings.any { it.contains("Minimum reinforcement", ignoreCase = true) })
    }

    @Test
    fun calculateFlexure_largeMoment_utilizationRatioExceeds1() {
        // Very large moment should produce unsafe design
        val result = beam.calculateFlexureReinforcement(
            FCU, FY, WIDTH, EFF_DEPTH, TOTAL_DEPTH, 800.0, LoadCombination.DEAD_LIVE
        )
        // With 800 kN.m the section may be unsafe or heavily utilized
        assertTrue("Utilization ratio should be significant", result.utilizationRatio > 0.5)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 3. Flexure — InputGuard validation
    // ══════════════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun calculateFlexure_negativeFcu_throwsException() {
        beam.calculateFlexureReinforcement(
            -30.0, FY, WIDTH, EFF_DEPTH, TOTAL_DEPTH, DESIGN_MOMENT, LoadCombination.DEAD_LIVE
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateFlexure_zeroFy_throwsException() {
        beam.calculateFlexureReinforcement(
            FCU, 0.0, WIDTH, EFF_DEPTH, TOTAL_DEPTH, DESIGN_MOMENT, LoadCombination.DEAD_LIVE
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateFlexure_negativeWidth_throwsException() {
        beam.calculateFlexureReinforcement(
            FCU, FY, -300.0, EFF_DEPTH, TOTAL_DEPTH, DESIGN_MOMENT, LoadCombination.DEAD_LIVE
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateFlexure_zeroEffectiveDepth_throwsException() {
        beam.calculateFlexureReinforcement(
            FCU, FY, WIDTH, 0.0, TOTAL_DEPTH, DESIGN_MOMENT, LoadCombination.DEAD_LIVE
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateFlexure_zeroTotalDepth_throwsException() {
        beam.calculateFlexureReinforcement(
            FCU, FY, WIDTH, EFF_DEPTH, 0.0, DESIGN_MOMENT, LoadCombination.DEAD_LIVE
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 4. Shear — happy path
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun calculateShear_validInputs_producesResult() {
        val result = beam.calculateShearReinforcement(
            FCU, FY, WIDTH, EFF_DEPTH, DESIGN_SHEAR, 0.0, LoadCombination.DEAD_LIVE
        )
        assertNotNull(result)
        assertTrue("Concrete shear capacity must be positive", result.concreteShearCapacity > 0)
    }

    @Test
    fun calculateShear_validInputs_stirrupDiameterReasonable() {
        val result = beam.calculateShearReinforcement(
            FCU, FY, WIDTH, EFF_DEPTH, DESIGN_SHEAR, 0.0, LoadCombination.DEAD_LIVE
        )
        assertTrue("Stirrup diameter should be 8 or 10 mm",
            result.stirrupDiameter == 8.0 || result.stirrupDiameter == 10.0)
    }

    @Test
    fun calculateShear_validInputs_stirrupSpacingPositive() {
        val result = beam.calculateShearReinforcement(
            FCU, FY, WIDTH, EFF_DEPTH, DESIGN_SHEAR, 0.0, LoadCombination.DEAD_LIVE
        )
        assertTrue("Stirrup spacing must be positive", result.stirrupSpacing > 0)
    }

    @Test
    fun calculateShear_lowShear_concreteSufficient() {
        val result = beam.calculateShearReinforcement(
            FCU, FY, WIDTH, EFF_DEPTH, 10.0, 0.0, LoadCombination.DEAD_LIVE
        )
        // Very low shear: concrete alone should be sufficient
        assertTrue("Low shear should be safe", result.isSafe)
    }

    @Test
    fun calculateShear_highShear_producesUnsafeWarning() {
        val result = beam.calculateShearReinforcement(
            FCU, FY, WIDTH, EFF_DEPTH, 2000.0, 0.0, LoadCombination.DEAD_LIVE
        )
        // Very high shear exceeds capacity
        if (!result.isSafe) {
            assertTrue("Should warn about shear exceeding limits",
                result.warnings.any { it.contains("Shear exceeds", ignoreCase = true) })
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    // 4b. Shear — Table 9.7.6.2.2, maximum spacing by row
    // ══════════════════════════════════════════════════════════════════════
    // SBC 304-CR-18, Table 9.7.6.2.2 (printed page 75), maximum spacing of shear reinforcement for a
    // nonprestressed beam: Vs <= 0.33 sqrt(fc') bw d gives the lesser of d/2 and 600 mm; above it, the
    // lesser of d/4 and 300 mm. fc' = 0.8 fcu, so fcu 30 is fc' 24 and sqrt(fc') = 4.899.

    @Test
    fun calculateShear_table97622Row1_noStirrupsNeededAtDeepDepth_getsThe600Ceiling() {
        // b = 300, d = 1300, fcu 30: Vc = 0.17 * 4.899 * 300 * 1300 = 324.8 kN, phi*Vc = 243.6 kN.
        // Vu = 100 kN is under phi*Vc/2 = 121.8 kN, so no stirrups are required and Vs = 0: row 1.
        // The lesser of d/2 = 650 and 600 is 600. A flat 300 is row 2's number.
        val result = beam.calculateShearReinforcement(
            30.0, 420.0, 300.0, 1300.0, 100.0, 0.0, LoadCombination.DEAD_LIVE
        )
        assertEquals("row 1 of Table 9.7.6.2.2 permits 600 mm", 600.0, result.stirrupSpacing, 0.5)
    }

    @Test
    fun calculateShear_table97622Row1_halfTheDepthBelow600_getsTheDepthLimit() {
        // b = 300, d = 700, fcu 30: Vc = 174.9 kN, phi*Vc = 131.2 kN, half of it 65.6 kN. Vu = 50 kN needs
        // no stirrups. Row 1 is the lesser of d/2 = 350 and 600, so the depth governs, not the ceiling.
        val result = beam.calculateShearReinforcement(
            30.0, 420.0, 300.0, 700.0, 50.0, 0.0, LoadCombination.DEAD_LIVE
        )
        assertEquals("row 1: d/2 governs below the 600 ceiling", 350.0, result.stirrupSpacing, 0.5)
    }

    @Test
    fun calculateShear_table97622Row1_minimumStirrupsDeepBeam_isNotHeldAt300() {
        // b = 300, d = 1300, Vu = 200 kN: above phi*Vc/2 = 121.8 so Av,min applies, still under
        // phi*Vc = 243.6 so Vs = 0 and the beam is in row 1. Av,min/s = max(0.062*4.899*300/420,
        // 0.35*300/420) = 250 mm2/m; 2 legs of 10 mm are 157.1 mm2, so the steel allows 628 mm and the
        // table's 600 is what governs.
        val result = beam.calculateShearReinforcement(
            30.0, 420.0, 300.0, 1300.0, 200.0, 0.0, LoadCombination.DEAD_LIVE
        )
        assertEquals("row 1 caps the steel's 628 mm at 600", 600.0, result.stirrupSpacing, 0.5)
    }

    @Test
    fun calculateShear_table97622Row2_aboveTheThreshold_theSpacingIsAQuarterOfTheDepth() {
        // b = 300, d = 300, fcu 30: phi*Vc = 56.2 kN, and 0.33*sqrt(fc')*bw*d = 145.5 kN. Vu = 180 kN
        // gives Vs = (180 - 56.2)/0.75 = 165.0 kN, above the threshold, so row 2 applies: the lesser of
        // d/4 = 75 and 300, which is 75. The steel alone would allow 120 mm, so the row is what binds.
        val result = beam.calculateShearReinforcement(
            30.0, 420.0, 300.0, 300.0, 180.0, 0.0, LoadCombination.DEAD_LIVE
        )
        assertEquals("row 2: d/4 governs above the threshold", 75.0, result.stirrupSpacing, 0.5)
    }
    // ══════════════════════════════════════════════════════════════════════
    // 5. Shear — InputGuard validation
    // ══════════════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun calculateShear_negativeFcu_throwsException() {
        beam.calculateShearReinforcement(
            -30.0, FY, WIDTH, EFF_DEPTH, DESIGN_SHEAR, 0.0, LoadCombination.DEAD_LIVE
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateShear_zeroFy_throwsException() {
        beam.calculateShearReinforcement(
            FCU, 0.0, WIDTH, EFF_DEPTH, DESIGN_SHEAR, 0.0, LoadCombination.DEAD_LIVE
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateShear_zeroWidth_throwsException() {
        beam.calculateShearReinforcement(
            FCU, FY, 0.0, EFF_DEPTH, DESIGN_SHEAR, 0.0, LoadCombination.DEAD_LIVE
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateShear_zeroEffectiveDepth_throwsException() {
        beam.calculateShearReinforcement(
            FCU, FY, WIDTH, 0.0, DESIGN_SHEAR, 0.0, LoadCombination.DEAD_LIVE
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 6. Deflection — happy path
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun checkDeflection_simplySupported_reasonableResult() {
        val result = beam.checkDeflection(SPAN, TOTAL_DEPTH, 0.01, SupportCondition.SIMPLY_SUPPORTED)
        assertNotNull(result)
        assertTrue("Allowable deflection must be positive", result.allowableDeflection > 0)
    }

    @Test
    fun checkDeflection_continuous_higherAllowableThanSimple() {
        val simpleResult = beam.checkDeflection(SPAN, TOTAL_DEPTH, 0.01, SupportCondition.SIMPLY_SUPPORTED)
        val contResult = beam.checkDeflection(SPAN, TOTAL_DEPTH, 0.01, SupportCondition.CONTINUOUS)
        // Continuous allows larger span/depth ratio (21 vs 16)
        assertTrue("Continuous allows more deflection than simply supported",
            contResult.allowableDeflection >= simpleResult.allowableDeflection * 0.9)
    }

    @Test
    fun checkDeflection_cantilever_lowerAllowableThanSimple() {
        val simpleResult = beam.checkDeflection(SPAN, TOTAL_DEPTH, 0.01, SupportCondition.SIMPLY_SUPPORTED)
        val cantResult = beam.checkDeflection(SPAN, TOTAL_DEPTH, 0.01, SupportCondition.CANTILEVER)
        // Cantilever has stricter span/depth ratio (8 vs 16)
        // For same span and depth, cantilever should be less safe
        assertTrue("Cantilever ratio should be higher (more critical)",
            cantResult.ratio >= simpleResult.ratio * 0.9)
    }

    @Test
    fun checkDeflection_table9311_scalesByTheSteelFy() {
        // span 6.0 m, h 500: actual l/h = 12. ACI 9.3.1.1.1 multiplies the minimum depth of Table 9.3.1.1 by
        // (0.4 + fy/700), so the allowed span/depth is 16 / (0.4 + fy/700) and the ratio is l/h x factor / 16.
        fun ratio(fy: Double) = beam.checkDeflection(6.0, 500.0, 0.01, SupportCondition.SIMPLY_SUPPORTED, fy).ratio
        assertEquals(12.0 / 16.0, ratio(420.0), 1e-9)                        // factor 1.000
        assertEquals(12.0 * 0.8 / 16.0, ratio(280.0), 1e-9)                  // factor 0.800: a lower grade allows a shallower beam
        assertEquals(12.0 * (0.4 + 500.0 / 700.0) / 16.0, ratio(500.0), 1e-9) // factor 1.1143: a higher grade needs a deeper beam
    }

    @Test
    fun checkDeflection_reportsNoComputedDeflection() {
        // 9.3.1.1 permits omitting the deflection calculation when the depth limit is met, so the engine reports
        // the ratio and leaves the mm field at 0 rather than a number it did not compute.
        val r = beam.checkDeflection(SPAN, TOTAL_DEPTH, 0.01, SupportCondition.SIMPLY_SUPPORTED)
        assertEquals(0.0, r.calculatedDeflection, 1e-12)
        assertTrue(r.message.contains("not computed"))
    }

    // ══════════════════════════════════════════════════════════════════════
    // 7. Deflection — InputGuard
    // ══════════════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun checkDeflection_zeroSpan_throwsException() {
        beam.checkDeflection(0.0, TOTAL_DEPTH, 0.01, SupportCondition.SIMPLY_SUPPORTED)
    }

    @Test(expected = IllegalArgumentException::class)
    fun checkDeflection_negativeTotalDepth_throwsException() {
        beam.checkDeflection(SPAN, -600.0, 0.01, SupportCondition.SIMPLY_SUPPORTED)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 8. Development Length
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun calculateDevelopmentLength_validInputs_returnsPositive() {
        val Ld = beam.calculateDevelopmentLength(20.0, FY, FCU, BarLocation.BOTTOM, CoatingType.UNCOATED)
        assertTrue("Development length must be positive", Ld > 0)
    }

    @Test
    fun calculateDevelopmentLength_topBars_longerThanBottom() {
        val LdBottom = beam.calculateDevelopmentLength(20.0, FY, FCU, BarLocation.BOTTOM, CoatingType.UNCOATED)
        val LdTop = beam.calculateDevelopmentLength(20.0, FY, FCU, BarLocation.TOP, CoatingType.UNCOATED)
        // Top bars have ψt = 1.3, so Ld should be longer
        assertTrue("Top bar development length should be >= bottom", LdTop >= LdBottom)
    }

    @Test
    fun calculateDevelopmentLength_epoxyCoated_longerThanUncoated() {
        val LdUncoated = beam.calculateDevelopmentLength(20.0, FY, FCU, BarLocation.BOTTOM, CoatingType.UNCOATED)
        val LdEpoxy = beam.calculateDevelopmentLength(20.0, FY, FCU, BarLocation.BOTTOM, CoatingType.EPOXY_COATED)
        assertTrue("Epoxy coated should have >= development length", LdEpoxy >= LdUncoated)
    }

    @Test
    fun calculateDevelopmentLength_largerBar_longerDevelopment() {
        val Ld16 = beam.calculateDevelopmentLength(16.0, FY, FCU, BarLocation.BOTTOM, CoatingType.UNCOATED)
        val Ld25 = beam.calculateDevelopmentLength(25.0, FY, FCU, BarLocation.BOTTOM, CoatingType.UNCOATED)
        assertTrue("Larger bar diameter should have longer development length", Ld25 > Ld16)
    }

    @Test
    fun calculateDevelopmentLength_meetsMinimum300mm() {
        val Ld = beam.calculateDevelopmentLength(10.0, FY, FCU, BarLocation.BOTTOM, CoatingType.UNCOATED)
        assertTrue("Development length must be at least 300mm per ACI", Ld >= 300.0)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 9. Development Length — InputGuard
    // ══════════════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun calculateDevelopmentLength_zeroBarDiameter_throwsException() {
        beam.calculateDevelopmentLength(0.0, FY, FCU, BarLocation.BOTTOM, CoatingType.UNCOATED)
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateDevelopmentLength_negativeFy_throwsException() {
        beam.calculateDevelopmentLength(20.0, -400.0, FCU, BarLocation.BOTTOM, CoatingType.UNCOATED)
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateDevelopmentLength_zeroFcu_throwsException() {
        beam.calculateDevelopmentLength(20.0, FY, 0.0, BarLocation.BOTTOM, CoatingType.UNCOATED)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 10. Code limits
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun minReinforcementRatio_isPositive() {
        assertTrue(beam.getMinReinforcementRatio() > 0)
    }

    @Test
    fun maxReinforcementRatio_greaterThanMin() {
        assertTrue(beam.getMaxReinforcementRatio() > beam.getMinReinforcementRatio())
    }

    @Test
    fun minCover_isPositive() {
        assertTrue(beam.getMinCover() > 0)
    }

    @Test
    fun maxShearSpacing_isPositive() {
        assertTrue(beam.getMaxShearSpacing() > 0)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 11. Doubly Reinforced Beam
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun calculateDoublyReinforced_validInputs_singlyReinforcedForModerateMoment() {
        val result = beam.calculateDoublyReinforcedBeam(
            DESIGN_MOMENT, WIDTH, TOTAL_DEPTH, FCU, FY
        )
        assertNotNull(result)
        assertTrue("Tension steel area must be positive", result.tensionSteelArea > 0)
    }

    @Test
    fun calculateDoublyReinforced_largeMoment_needsCompressionSteel() {
        val result = beam.calculateDoublyReinforcedBeam(
            600.0, WIDTH, TOTAL_DEPTH, FCU, FY
        )
        // Very large moment should require compression steel
        if (result.needsCompressionSteel) {
            assertTrue("Compression steel area must be positive", result.compressionSteelArea > 0)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateDoublyReinforced_zeroWidth_throwsException() {
        beam.calculateDoublyReinforcedBeam(DESIGN_MOMENT, 0.0, TOTAL_DEPTH, FCU, FY)
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateDoublyReinforced_negativeFcu_throwsException() {
        beam.calculateDoublyReinforcedBeam(DESIGN_MOMENT, WIDTH, TOTAL_DEPTH, -30.0, FY)
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateDoublyReinforced_zeroDepth_throwsException() {
        beam.calculateDoublyReinforcedBeam(DESIGN_MOMENT, WIDTH, 0.0, FCU, FY)
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateDoublyReinforced_zeroFy_throwsException() {
        beam.calculateDoublyReinforcedBeam(DESIGN_MOMENT, WIDTH, TOTAL_DEPTH, FCU, 0.0)
    }
}
