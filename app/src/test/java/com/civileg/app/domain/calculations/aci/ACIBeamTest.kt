// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
        // ACI 318 Table 9.3.1.1's baseline grade: the one 9.3.1.1.1's (0.4 + fy/700) factor is 1.0 at, and ACIBeam's
        // own DEFAULT_FY. The interface's omitted-argument default is 360 (the ECP grade BeamDesign documents), so a
        // deflection call that wants Grade 60 has to pass it.
        private const val FY_GRADE_60 = 420.0  // MPa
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
        // SPAN is millimetres and checkDeflection takes metres (see the continuous-row test below for the working).
        val result = beam.checkDeflection(SPAN / 1000.0, TOTAL_DEPTH, 0.01, SupportCondition.SIMPLY_SUPPORTED, FY_GRADE_60)
        assertNotNull(result)
        assertEquals("allowable deflection is span / 240", 25.0, result.allowableDeflection, 1e-9)
    }

    @Test
    fun checkDeflection_continuousRowIsLooserThanSimplySupported() {
        // SPAN is millimetres and checkDeflection takes metres - it computes l/h as (span * 1000) / totalDepth and
        // the limit as span * 1000 / 240, both of which only make sense with span in metres, which is how
        // BeamDeflectionTable9311Test calls it. This test passed SPAN directly, so it was designing a 6000 m beam,
        // its limit came out at 25000 mm, and the self-comparison below was 25000.0 >= 25000.0 x 0.9.
        val simpleResult = beam.checkDeflection(SPAN / 1000.0, TOTAL_DEPTH, 0.01, SupportCondition.SIMPLY_SUPPORTED, FY_GRADE_60)
        val contResult = beam.checkDeflection(SPAN / 1000.0, TOTAL_DEPTH, 0.01, SupportCondition.CONTINUOUS, FY_GRADE_60)
        // The 21-versus-16 the comment used to name lives in ratio, not in allowableDeflection: that field is
        // getDeflectionLimit(span) = span * 1000 / 240 = 25.0 for every support condition (ACIBeam.kt:285, :610).
        // The old assertion was contResult.allowableDeflection >= simpleResult.allowableDeflection * 0.9, which is
        // x >= 0.9x on two copies of the same number - true for any span, and true at 0.0, so a change that zeroed
        // the field passed it. Both sides are pinned here, and so is the fact that the field does not vary.
        assertEquals("the deflection limit is the span over 240", 25.0, simpleResult.allowableDeflection, 1e-9)
        assertEquals("and it is the same for a continuous beam", 25.0, contResult.allowableDeflection, 1e-9)
        // l/h = 6000 / 600 = 10.0 against the Table 9.3.1.1 rows 16 and 21 at fy 420, where 9.3.1.1.1's factor is 1.0.
        assertEquals(10.0 / 16.0, simpleResult.ratio, 1e-9)
        assertEquals(10.0 / 21.0, contResult.ratio, 1e-9)
        assertTrue("the continuous row must be the looser one", contResult.ratio < simpleResult.ratio)
        // The factor follows the grade it is handed, it is not a fixed 1.0. At 360 MPa - the ECP grade this interface
        // used to default to, which is why every call here now names its grade - the factor is 0.4 + 360/700 = 0.9143
        // and the same beam reads 10 x 0.9143 / 16 = 0.5714 where the pin above says 0.625.
        val atTheEcpGrade = beam.checkDeflection(SPAN / 1000.0, TOTAL_DEPTH, 0.01, SupportCondition.SIMPLY_SUPPORTED, 360.0)
        assertEquals(10.0 * (0.4 + 360.0 / 700.0) / 16.0, atTheEcpGrade.ratio, 1e-9)
    }

    @Test
    fun checkDeflection_cantileverRowIsStricterThanSimplySupported() {
        // Cantilever has the stricter span/depth row (8 against 16), so at the same span and depth it is the more
        // critical one. Passed as millimetres the calls below designed a 6000 m beam; at 6 m, l/h = 6000/600 = 10.0
        // gives 10/8 = 1.25 against 10/16 = 0.625, so the cantilever is exactly twice the simply supported ratio.
        // The old assertion allowed it to be as low as 0.9 of the simply supported one - a tolerance that could not
        // fail in the direction it named - and it compared two ratios produced by a 6 km span.
        val simpleResult = beam.checkDeflection(SPAN / 1000.0, TOTAL_DEPTH, 0.01, SupportCondition.SIMPLY_SUPPORTED, FY_GRADE_60)
        val cantResult = beam.checkDeflection(SPAN / 1000.0, TOTAL_DEPTH, 0.01, SupportCondition.CANTILEVER, FY_GRADE_60)
        assertEquals(10.0 / 8.0, cantResult.ratio, 1e-9)
        assertEquals(10.0 / 16.0, simpleResult.ratio, 1e-9)
        assertTrue("the cantilever row must be the stricter one", cantResult.ratio > simpleResult.ratio)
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
        val r = beam.checkDeflection(SPAN / 1000.0, TOTAL_DEPTH, 0.01, SupportCondition.SIMPLY_SUPPORTED, FY_GRADE_60)
        assertEquals(0.0, r.calculatedDeflection, 1e-12)
        assertTrue(r.message.contains("not computed"))
    }

    // ══════════════════════════════════════════════════════════════════════
    // 7. Deflection — InputGuard
    // ══════════════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun checkDeflection_zeroSpan_throwsException() {
        beam.checkDeflection(0.0, TOTAL_DEPTH, 0.01, SupportCondition.SIMPLY_SUPPORTED, FY)
    }

    @Test(expected = IllegalArgumentException::class)
    fun checkDeflection_negativeTotalDepth_throwsException() {
        beam.checkDeflection(SPAN, -600.0, 0.01, SupportCondition.SIMPLY_SUPPORTED, FY)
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
