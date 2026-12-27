// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam.FlangeContinuity
import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam.FlangeEquation
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ECP 203-2025 clause 6-3-1-8. Two equations, each the smaller of a slab term and a span term:
 * Eq [6-27a] for a T section is 16 t_s + b or L2/5 + b, Eq [6-27b] for an L section is 6 t_s + b or
 * L2/10 + b. Both the slab coefficient and the divisor are shape-dependent. L2 is the
 * distance between contraflexure points: the span when simply supported, 0.80 of it when continuous
 * at one end, 0.70 when continuous at both. The where-block caps the width at b plus half the
 * distance between the two adjacent beams, and asks t_s >= 80 mm where the slab is counted on shear.
 * Every expected value below is worked by hand from the printed clause, not read back off the engine.
 */
class ECPFlangeWidthTest {

    private val engine = ECPAdvancedBeam()

    @Test
    fun caseA_T_simplySupported_bothTermsGive1850() {
        // b = 2000, t_s = 100, b_w = 250, L = 8000: 16 x 100 + 250 = 1850, 8000/5 + 250 = 1850
        val r = engine.effectiveFlangeWidth(
            2000.0, 100.0, 250.0, 8000.0,
            FlangeEquation.T_SECTION, FlangeContinuity.SIMPLY_SUPPORTED, 4000.0, false
        )
        assertEquals(1850.0, r.value, 0.5)
    }

    @Test
    fun caseB_T_simplySupported_spanTermBindsAt1500() {
        // b = 2500, t_s = 120, b_w = 300, L = 6000: 16 x 120 + 300 = 2220, 6000/5 + 300 = 1500
        val r = engine.effectiveFlangeWidth(
            2500.0, 120.0, 300.0, 6000.0,
            FlangeEquation.T_SECTION, FlangeContinuity.SIMPLY_SUPPORTED, 4000.0, false
        )
        assertEquals(1500.0, r.value, 0.5)
    }

    @Test
    fun L_section_continuousBothEnds_usesTenthOfL2() {
        // L2 = 0.70 x 6000 = 4200; 4200/10 + 300 = 720; 16 x 120 + 300 = 2220
        val r = engine.effectiveFlangeWidth(
            2500.0, 120.0, 300.0, 6000.0,
            FlangeEquation.L_SECTION, FlangeContinuity.CONTINUOUS_BOTH_ENDS, 4000.0, false
        )
        assertEquals(720.0, r.value, 0.5)
    }

    @Test
    fun T_section_continuousOneEnd_usesPointEightOfSpan() {
        // L2 = 0.80 x 6000 = 4800; 4800/5 + 300 = 1260; 16 x 120 + 300 = 2220
        val r = engine.effectiveFlangeWidth(
            2500.0, 120.0, 300.0, 6000.0,
            FlangeEquation.T_SECTION, FlangeContinuity.CONTINUOUS_ONE_END, 4000.0, false
        )
        assertEquals(1260.0, r.value, 0.5)
    }

    @Test
    fun L_section_slabTermGoverns_usesSixTimesTheSlab_notSixteen() {
        // b = 250, t_s = 120, b_w = 250, L = 20000: L2/10 + b = 2250, 6 x 120 + 250 = 970,
        // b + spacing/2 = 250 + 2000 = 2250. The slab term governs, so the six-times slab term shows: 970.
        // The same inputs on a T section give 16 x 120 + 250 = 2170, which is what the L section
        // returned while both equations shared the T section's slab coefficient.
        val l = engine.effectiveFlangeWidth(
            2000.0, 120.0, 250.0, 20000.0,
            FlangeEquation.L_SECTION, FlangeContinuity.SIMPLY_SUPPORTED, 4000.0, false
        )
        assertEquals(970.0, l.value, 0.5)
        // The T section takes a flange width above its slab term on purpose: b is one of the four printed
        // candidates, so with b = 2000 the minimum is b and the assertion would test b, not 16 t_s. At
        // b = 3000 the slab term 16 x 120 + 250 = 2170 is the smallest of 3000, 4250, 2170 and 2250.
        val t = engine.effectiveFlangeWidth(
            3000.0, 120.0, 250.0, 20000.0,
            FlangeEquation.T_SECTION, FlangeContinuity.SIMPLY_SUPPORTED, 4000.0, false
        )
        assertEquals(2170.0, t.value, 0.5)
    }

    @Test
    fun adjacentBeamCap_bindsAtHalfTheSpacing() {
        // b = 300, spacing = 1200: cap = 300 + 600 = 900, below 12000/5 + 300 = 2700 and 16 x 200 + 300 = 3500
        val r = engine.effectiveFlangeWidth(
            3000.0, 200.0, 300.0, 12000.0,
            FlangeEquation.T_SECTION, FlangeContinuity.SIMPLY_SUPPORTED, 1200.0, false
        )
        assertEquals(900.0, r.value, 0.5)
    }

    @Test(expected = IllegalArgumentException::class)
    fun slabCountedOnShear_below80mm_isRefused() {
        engine.effectiveFlangeWidth(
            2500.0, 60.0, 300.0, 6000.0,
            FlangeEquation.T_SECTION, FlangeContinuity.SIMPLY_SUPPORTED, 4000.0, true
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun missingAdjacentBeamSpacing_isRefused() {
        engine.effectiveFlangeWidth(
            2500.0, 120.0, 300.0, 6000.0,
            FlangeEquation.T_SECTION, FlangeContinuity.SIMPLY_SUPPORTED, 0.0, false
        )
    }
}
