// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACISlab
import com.civileg.app.domain.calculations.ecp.ECPSlab
import com.civileg.app.domain.calculations.sbc.SBCSlab
import com.civileg.app.domain.entities.SupportCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-2018 Table 7.3.1.1 (minimum thickness of solid nonprestressed one-way slabs), read from the printed table:
 * simply supported l/20, one end continuous l/24, both ends continuous l/28, cantilever l/10, for fy = 420 and
 * normalweight concrete. §7.3.1.1.1 multiplies those expressions by (0.4 + fy/700) for any other fy.
 *
 * Every value below is hand arithmetic on the printed table. The tests enter through the code's own functions
 * (getMinSlabThickness and checkSlabThickness) rather than re-implementing the ratios.
 */
class SlabThicknessTable7311Test {

    private val aci = ACISlab()
    private val sbc = SBCSlab()

    /**
     * The direction the other tests do not cover: a slab thinner than the table minimum must not read safe, and
     * the message must name both numbers. Without this the comparison could be removed and every other test here
     * would still pass, which is how the check spent its life reporting a pass for every input.
     */
    @Test
    fun `checkSlabThickness below the table minimum is not met`() {
        // Span 4000 mm simply supported, fy 420: required = 4000 / 20 = 200 mm, so 180 provided is below it.
        val below = aci.checkSlabThickness(4000.0, SupportCondition.SIMPLY_SUPPORTED, 420.0, 180.0, false)
        assertFalse("a slab below the table minimum must not read safe", below.isSafe)
        assertEquals("required thickness is the table minimum", 200.0, below.requiredThickness, 0.5)
        assertEquals("provided thickness is the one passed in", 180.0, below.providedThickness, 0.5)
        assertTrue(
            "the message must name the provided and the required thickness",
            below.recommendation.contains("180") && below.recommendation.contains("200")
        )

        val atMinimum = aci.checkSlabThickness(4000.0, SupportCondition.SIMPLY_SUPPORTED, 420.0, 200.0, false)
        assertTrue("a slab exactly at the minimum meets it", atMinimum.isSafe)

        // The thickness check computes no deflection, so the ratio must not arrive as a plausible number.
        assertTrue("the deflection ratio is not computed by this check", below.deflectionRatio.isNaN())
    }

    /** Span 6000 mm: l/20 = 300.0, l/24 = 250.0, l/28 = 214.2857, l/10 = 600.0. */
    @Test
    fun `ACI minimum thickness pins all four support conditions`() {
        assertEquals("simply supported l/20", 300.0, aci.getMinSlabThickness(6000.0, SupportCondition.SIMPLY_SUPPORTED), 1e-9)
        assertEquals("one end continuous l/24", 250.0, aci.getMinSlabThickness(6000.0, SupportCondition.ONE_END_CONTINUOUS), 1e-9)
        assertEquals("both ends continuous l/28", 6000.0 / 28.0, aci.getMinSlabThickness(6000.0, SupportCondition.CONTINUOUS), 1e-9)
        assertEquals("cantilever l/10", 600.0, aci.getMinSlabThickness(6000.0, SupportCondition.CANTILEVER), 1e-9)
    }

    @Test
    fun `SBC minimum thickness pins all four support conditions`() {
        assertEquals("simply supported l/20", 300.0, sbc.getMinSlabThickness(6000.0, SupportCondition.SIMPLY_SUPPORTED), 1e-9)
        assertEquals("one end continuous l/24", 250.0, sbc.getMinSlabThickness(6000.0, SupportCondition.ONE_END_CONTINUOUS), 1e-9)
        assertEquals("both ends continuous l/28", 6000.0 / 28.0, sbc.getMinSlabThickness(6000.0, SupportCondition.CONTINUOUS), 1e-9)
        assertEquals("cantilever l/10", 600.0, sbc.getMinSlabThickness(6000.0, SupportCondition.CANTILEVER), 1e-9)
    }

    /**
     * Span 4000 mm, simply supported, so the base expression is 4000/20 = 200.0 mm and §7.3.1.1.1 gives:
     * fy 400 -> 200 x (0.4 + 400/700) = 200 x 0.9714286 = 194.2857 mm
     * fy 420 -> 200 x (0.4 + 420/700) = 200 x 1.0000000 = 200.0 mm
     * fy 500 -> 200 x (0.4 + 500/700) = 200 x 1.1142857 = 222.8571 mm
     */
    @Test
    fun `the fy modifier is 0_4 plus fy over 700 in ACI`() {
        assertEquals("fy 400", 194.28571428571428, aci.checkSlabThickness(4000.0, SupportCondition.SIMPLY_SUPPORTED, 400.0, 500.0, false).requiredThickness, 1e-6)
        assertEquals("fy 420", 200.0, aci.checkSlabThickness(4000.0, SupportCondition.SIMPLY_SUPPORTED, 420.0, 500.0, false).requiredThickness, 1e-6)
        assertEquals("fy 500", 222.85714285714286, aci.checkSlabThickness(4000.0, SupportCondition.SIMPLY_SUPPORTED, 500.0, 500.0, false).requiredThickness, 1e-6)
    }

    @Test
    fun `the fy modifier is 0_4 plus fy over 700 in SBC`() {
        assertEquals("fy 400", 194.28571428571428, sbc.checkSlabThickness(4000.0, SupportCondition.SIMPLY_SUPPORTED, 400.0, 500.0, false).requiredThickness, 1e-6)
        assertEquals("fy 420", 200.0, sbc.checkSlabThickness(4000.0, SupportCondition.SIMPLY_SUPPORTED, 420.0, 500.0, false).requiredThickness, 1e-6)
        assertEquals("fy 500", 222.85714285714286, sbc.checkSlabThickness(4000.0, SupportCondition.SIMPLY_SUPPORTED, 500.0, 500.0, false).requiredThickness, 1e-6)
    }

    /** The 4 m simply supported slab at fy 500: both codes must give 222.857 mm, and neither may be thinner than the table. */
    @Test
    fun `ACI and SBC agree at fy 500 on a 4 m simply supported slab`() {
        val a = aci.checkSlabThickness(4000.0, SupportCondition.SIMPLY_SUPPORTED, 500.0, 500.0, false).requiredThickness
        val s = sbc.checkSlabThickness(4000.0, SupportCondition.SIMPLY_SUPPORTED, 500.0, 500.0, false).requiredThickness
        assertEquals(222.85714285714286, a, 1e-6)
        assertEquals(a, s, 1e-9)
    }

    /**
     * ECP 203-2025 6-2-1-2-1: L/30 simply supported, L/35 continuous one end, L/40 both ends, floor 80 mm.
     * Span 6000 mm: 6000/30 = 200.0, 6000/35 = 171.4286.
     */
    @Test
    fun `ECP minimum thickness pins the one-end row its own comment states`() {
        val ecp = ECPSlab()
        assertEquals("simply supported L/30", 200.0, ecp.getMinSlabThickness(6000.0, SupportCondition.SIMPLY_SUPPORTED), 1e-9)
        assertEquals("one end continuous L/35", 6000.0 / 35.0, ecp.getMinSlabThickness(6000.0, SupportCondition.ONE_END_CONTINUOUS), 1e-9)
        assertEquals("continuous, L/35 because this signature carries no end count", 6000.0 / 35.0, ecp.getMinSlabThickness(6000.0, SupportCondition.CONTINUOUS), 1e-9)
        // Cantilever has no implemented ECP 203-2025 6-2-1-2-1 rule and the page does not offer it, so the documented
        // refusal stands rather than an invented ratio.
        var refused = false
        try {
            ecp.getMinSlabThickness(6000.0, SupportCondition.CANTILEVER)
        } catch (e: IllegalArgumentException) {
            refused = true
        }
        assertTrue("cantilever must refuse rather than invent an ECP ratio", refused)
    }
}
