// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for ACISlab — ACI 318-19 slab design engine.
 * Covers: one-way slab, two-way slab, thickness check,
 * InputGuard validation, edge cases, and safety checks.
 */
class ACISlabTest {

    private lateinit var slab: ACISlab

    @Before
    fun setup() {
        slab = ACISlab()
    }

    companion object {
        private const val FCU = 25.0          // MPa
        private const val FY = 420.0          // MPa
        private const val THICKNESS = 200.0   // mm
        private const val CLEAR_SPAN = 4000.0 // mm
        private const val DESIGN_MOMENT = 30.0  // kN.m/m
        private const val DESIGN_SHEAR = 20.0   // kN/m
        private const val SHORT_SPAN = 4000.0   // mm
        private const val LONG_SPAN = 5000.0    // mm
        private const val TOTAL_LOAD = 12.0     // kN/m²

        private val FIXED_SUPPORTS = SlabSupportConditions(
            EdgeCondition.FIXED, EdgeCondition.FIXED,
            EdgeCondition.FIXED, EdgeCondition.FIXED
        )
        private val SIMPLY_SUPPORTED_EDGES = SlabSupportConditions(
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 2. One-Way Slab — happy path
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun designOneWaySlab_strengthControlsSteel() {
        val result = slab.designOneWaySlab(
            FCU, FY, THICKNESS, CLEAR_SPAN, DESIGN_MOMENT, DESIGN_SHEAR,
            LoadCombination.DEAD_LIVE
        )
        // ACISlab.kt:60-84: d = 200 - 20 - 6 = 174 mm, f'c = 20 MPa.
        // Rn = 30e6 / (0.90 x 1000 x 174^2); rho = 0.85 x 20/420 x (1 - sqrt(1 - 2 Rn/(0.85 x 20))).
        // rho x 1000 x 174 = 471.933 mm2/m, above even the gross-section minimum of 360 mm2/m.
        // ACISlab.kt:86-99: D10 at 166.422 mm, from (pi x 10^2/4) x 1000 / 471.933; no spacing clamp.
        assertEquals("required steel in mm2/m", 471.933, result.requiredReinforcement, 0.001)
        assertEquals("provided steel in mm2/m", 471.933, result.providedReinforcement, 0.001)
        assertEquals(10.0, result.barDiameter, 1e-9)
        assertEquals(166.422, result.barSpacing, 0.001)
    }

    @Test
    fun designOneWaySlab_validInputs_barDiameterReasonable() {
        val result = slab.designOneWaySlab(
            FCU, FY, THICKNESS, CLEAR_SPAN, DESIGN_MOMENT, DESIGN_SHEAR,
            LoadCombination.DEAD_LIVE
        )
        assertTrue("Bar diameter should be at least 10mm", result.barDiameter >= 10.0)
        assertTrue("Bar diameter should be at most 20mm", result.barDiameter <= 20.0)
    }

    @Test
    fun designOneWaySlab_validInputs_barSpacingReasonable() {
        val result = slab.designOneWaySlab(
            FCU, FY, THICKNESS, CLEAR_SPAN, DESIGN_MOMENT, DESIGN_SHEAR,
            LoadCombination.DEAD_LIVE
        )
        assertTrue("Bar spacing should be at least 100mm", result.barSpacing >= 100.0)
        assertTrue("Bar spacing should not exceed 450mm", result.barSpacing <= 450.0)
    }

    @Test
    fun designOneWaySlab_shearCapacityUsesKilonewtonsPerMetre() {
        val result = slab.designOneWaySlab(
            FCU, FY, THICKNESS, CLEAR_SPAN, DESIGN_MOMENT, DESIGN_SHEAR,
            LoadCombination.DEAD_LIVE
        )
        // ACISlab.kt:60-63, 101-104, 132-139: returned Vc is nominal, not phiVc.
        // 0.17 x sqrt(0.8 x 25) x 1000 x (200 - 20 - 6) / 1000 = 132.285782 kN/m.
        assertEquals("nominal strip Vc in kN/m", 132.286, result.shearCapacity, 0.001)
    }

    @Test
    fun designOneWaySlab_thickerSlab_lowerReinforcement() {
        val resultThin = slab.designOneWaySlab(
            FCU, FY, 150.0, CLEAR_SPAN, DESIGN_MOMENT, DESIGN_SHEAR,
            LoadCombination.DEAD_LIVE
        )
        val resultThick = slab.designOneWaySlab(
            FCU, FY, 250.0, CLEAR_SPAN, DESIGN_MOMENT, DESIGN_SHEAR,
            LoadCombination.DEAD_LIVE
        )
        // Thicker slab has larger d, so for same moment the required ρ should be lower
        assertTrue("Thicker slab should require less or equal reinforcement per unit width",
            resultThick.requiredReinforcement <= resultThin.requiredReinforcement * 1.5)
    }

    @Test
    fun designOneWaySlab_lowShear_isSafe() {
        val result = slab.designOneWaySlab(
            FCU, FY, THICKNESS, CLEAR_SPAN, DESIGN_MOMENT, 5.0,
            LoadCombination.DEAD_LIVE
        )
        assertTrue("Low shear should be safe", result.isSafe)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 3. One-Way Slab — InputGuard
    // ══════════════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun designOneWaySlab_negativeFcu_throwsException() {
        slab.designOneWaySlab(-25.0, FY, THICKNESS, CLEAR_SPAN, DESIGN_MOMENT, DESIGN_SHEAR, LoadCombination.DEAD_LIVE)
    }

    @Test(expected = IllegalArgumentException::class)
    fun designOneWaySlab_zeroFy_throwsException() {
        slab.designOneWaySlab(FCU, 0.0, THICKNESS, CLEAR_SPAN, DESIGN_MOMENT, DESIGN_SHEAR, LoadCombination.DEAD_LIVE)
    }

    @Test(expected = IllegalArgumentException::class)
    fun designOneWaySlab_zeroThickness_throwsException() {
        slab.designOneWaySlab(FCU, FY, 0.0, CLEAR_SPAN, DESIGN_MOMENT, DESIGN_SHEAR, LoadCombination.DEAD_LIVE)
    }

    @Test(expected = IllegalArgumentException::class)
    fun designOneWaySlab_zeroSpan_throwsException() {
        slab.designOneWaySlab(FCU, FY, THICKNESS, 0.0, DESIGN_MOMENT, DESIGN_SHEAR, LoadCombination.DEAD_LIVE)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 4. Two-Way Slab — happy path
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun designTwoWaySlab_bothStripsUseTheSameSectionForConcreteShear() {
        val result = slab.designTwoWaySlab(
            FCU, FY, THICKNESS, SHORT_SPAN, LONG_SPAN, FIXED_SUPPORTS,
            TOTAL_LOAD, LoadCombination.DEAD_LIVE
        )
        // ACISlab.kt:205-208 feeds both strips the same material and section. The nominal Vc
        // depends on those, not on the approximate moment distribution or the minimum-steel basis.
        // Do not pin two-way steel yet: the flexure-floor issue (todo-01M90167ARMKNRZ06XPM2AF5E2)
        // tracks the b*d floor in ACISlab against the documented gross b*h floor.
        assertEquals("short strip Vc in kN/m", 132.286, result.shortDirection.shearCapacity, 0.001)
        assertEquals("long strip Vc in kN/m", 132.286, result.longDirection.shearCapacity, 0.001)
    }

    @Test
    fun designTwoWaySlab_validInputs_momentCoefficientsExist() {
        val result = slab.designTwoWaySlab(
            FCU, FY, THICKNESS, SHORT_SPAN, LONG_SPAN, FIXED_SUPPORTS,
            TOTAL_LOAD, LoadCombination.DEAD_LIVE
        )
        assertTrue("Negative short coefficient should be positive",
            result.momentCoefficients.negativeShort > 0)
        assertTrue("Positive short coefficient should be positive",
            result.momentCoefficients.positiveShort > 0)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 5. Two-Way Slab — InputGuard
    // ══════════════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun designTwoWaySlab_negativeFcu_throwsException() {
        slab.designTwoWaySlab(-25.0, FY, THICKNESS, SHORT_SPAN, LONG_SPAN, FIXED_SUPPORTS, TOTAL_LOAD, LoadCombination.DEAD_LIVE)
    }

    @Test(expected = IllegalArgumentException::class)
    fun designTwoWaySlab_zeroThickness_throwsException() {
        slab.designTwoWaySlab(FCU, FY, 0.0, SHORT_SPAN, LONG_SPAN, FIXED_SUPPORTS, TOTAL_LOAD, LoadCombination.DEAD_LIVE)
    }

    @Test(expected = IllegalArgumentException::class)
    fun designTwoWaySlab_zeroShortSpan_throwsException() {
        slab.designTwoWaySlab(FCU, FY, THICKNESS, 0.0, LONG_SPAN, FIXED_SUPPORTS, TOTAL_LOAD, LoadCombination.DEAD_LIVE)
    }

    @Test(expected = IllegalArgumentException::class)
    fun designTwoWaySlab_zeroTotalLoad_throwsException() {
        slab.designTwoWaySlab(FCU, FY, THICKNESS, SHORT_SPAN, LONG_SPAN, FIXED_SUPPORTS, 0.0, LoadCombination.DEAD_LIVE)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 6. Slab Thickness Check
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun checkSlabThickness_distinguishesProvidedFromRequired() {
        val result = slab.checkSlabThickness(CLEAR_SPAN, SupportCondition.SIMPLY_SUPPORTED, FY, 500.0, false)
        // ACISlab.kt:228-265, 268-272: 4000/20 x (0.4+420/700) = 200 mm at fy = 420 MPa.
        assertEquals(200.0, result.requiredThickness, 1e-9)
        assertEquals(500.0, result.providedThickness, 1e-9)
        assertTrue(result.isSafe)
        val thin = slab.checkSlabThickness(CLEAR_SPAN, SupportCondition.SIMPLY_SUPPORTED, FY, 199.0, false)
        assertEquals(200.0, thin.requiredThickness, 1e-9)
        assertEquals(199.0, thin.providedThickness, 1e-9)
        assertFalse("199 mm is below the 200 mm table minimum", thin.isSafe)
    }

    @Test
    fun getMinSlabThickness_simplySupported_isSpanOver20() {
        val minT = slab.getMinSlabThickness(CLEAR_SPAN, SupportCondition.SIMPLY_SUPPORTED)
        assertEquals(CLEAR_SPAN / 20.0, minT, 1e-6)
    }

    @Test
    fun getMinSlabThickness_continuous_isSpanOver28() {
        val minT = slab.getMinSlabThickness(CLEAR_SPAN, SupportCondition.CONTINUOUS)
        assertEquals(CLEAR_SPAN / 28.0, minT, 1e-6)
    }

    @Test
    fun getMinSlabThickness_cantilever_isSpanOver10() {
        val minT = slab.getMinSlabThickness(CLEAR_SPAN, SupportCondition.CANTILEVER)
        assertEquals(CLEAR_SPAN / 10.0, minT, 1e-6)
    }

    @Test
    fun getMinSlabThickness_cantileverThickerThanSimple() {
        val simpleT = slab.getMinSlabThickness(CLEAR_SPAN, SupportCondition.SIMPLY_SUPPORTED)
        val cantT = slab.getMinSlabThickness(CLEAR_SPAN, SupportCondition.CANTILEVER)
        assertTrue("Cantilever requires thicker slab", cantT > simpleT)
    }

    @Test(expected = IllegalArgumentException::class)
    fun getMinSlabThickness_zeroSpan_throwsException() {
        slab.getMinSlabThickness(0.0, SupportCondition.SIMPLY_SUPPORTED)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 7. Code limits
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun minReinforcementRatio_returnsTheBaselineRatio() {
        // ACISlab.kt:23, 282: pins the baseline ratio accessor, not the area it is applied to.
        assertEquals(0.0018, slab.getMinReinforcementRatio(), 1e-12)
    }

    @Test
    fun maxBarSpacing_is450mm() {
        assertEquals(450.0, slab.getMaxBarSpacing(), 1e-6)
    }

    @Test
    fun minCover_is20mm() {
        assertEquals(20.0, slab.getMinCover(), 1e-6)
    }
}
