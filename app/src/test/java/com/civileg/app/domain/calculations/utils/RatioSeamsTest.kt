package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two ratios the engine stores, pinned where they decide: at the limit and one step past it.
 *
 * Both are pure functions taking the two numbers that make the ratio, which is the point of the seam.
 * A test can hand in 320 kPa against a 200 kPa allowable and read 1.6 back; before the seam the only
 * way to reach the ratio was to let the engine size a footing and then assert the ratio equalled what
 * the same function returned.
 */
class RatioSeamsTest {

    // ── soil pressure: q / q_allow ─────────────────────────────────────────

    @Test
    fun `soil pressure at the allowable is exactly the limit`() {
        assertEquals(1.0, RatioSeams.soilPressure(200.0, 200.0), 0.0)
    }

    @Test
    fun `soil pressure one step past the allowable is above the limit and is not banded`() {
        // 320 / 200 = 1.6. The removed 0.0..1.5 clamp would have printed this as 150 per cent.
        assertEquals(1.6, RatioSeams.soilPressure(320.0, 200.0), 1e-12)
        assertTrue(
            "a ratio above 1.0 is a failure and must read above 1.0",
            RatioSeams.soilPressure(320.0, 200.0) > 1.0
        )
    }

    @Test
    fun `soil pressure below the allowable is below the limit`() {
        assertEquals(0.5, RatioSeams.soilPressure(100.0, 200.0), 0.0)
    }

    @Test
    fun `soil pressure at the verdict threshold reads the verdict threshold`() {
        // The strap footing verdict refuses q above soil x 1.001; at exactly that pressure the ratio is 1.001.
        assertEquals(1.001, RatioSeams.soilPressure(200.2, 200.0), 1e-12)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a zero allowable soil pressure has no ratio and is refused`() {
        RatioSeams.soilPressure(100.0, 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a negative allowable soil pressure has no ratio and is refused`() {
        RatioSeams.soilPressure(100.0, -50.0)
    }

    // ── steel fit: As,req / As,prov ────────────────────────────────────────

    @Test
    fun `steel fit at the required area is exactly the limit`() {
        assertEquals(1.0, RatioSeams.steelFit(1200.0, 1200.0), 0.0)
    }

    @Test
    fun `steel fit one step short of the required area is above the limit`() {
        assertEquals(1.2, RatioSeams.steelFit(1200.0, 1000.0), 1e-12)
    }

    @Test
    fun `steel fit on a lightly loaded slab reads its real fit, not the old floor`() {
        // 48 / 1200 = 0.04. The removed 0.1 floor printed this as a tenth of the way to the limit.
        assertEquals(0.04, RatioSeams.steelFit(48.0, 1200.0), 1e-12)
    }

    @Test
    fun `steel fit divides by one when the provided area is zero`() {
        assertEquals(1200.0, RatioSeams.steelFit(1200.0, 0.0), 1e-12)
        assertTrue(
            "the floor is on the divisor, so a zero provided area gives a finite quotient",
            RatioSeams.steelFit(1200.0, 0.0).isFinite()
        )
    }

    // ── beam: demand over capacity ────────────────────────────────────────

    @Test
    fun `moment utilization at the capacity is exactly the limit`() {
        assertEquals(1.0, RatioSeams.momentUtilization(180.0, 180.0), 0.0)
    }

    @Test
    fun `moment utilization one step past the capacity reads above the limit`() {
        // 396 / 180 = 2.2. Nothing caps it, so a beam at 220 per cent reads 2.2 and not 1.5.
        assertEquals(2.2, RatioSeams.momentUtilization(396.0, 180.0), 1e-12)
    }

    @Test
    fun `shear utilization at the capacity is exactly the limit`() {
        assertEquals(1.0, RatioSeams.shearUtilization(250.0, 250.0), 0.0)
    }

    @Test
    fun `shear utilization one step past the capacity reads above the limit`() {
        assertEquals(1.2, RatioSeams.shearUtilization(300.0, 250.0), 1e-12)
    }

    @Test
    fun `a zero capacity gives a finite quotient through the divisor floor`() {
        // The floor is a division guard, not a limit: 180 / 1e-9 is finite and enormous, not an infinity.
        assertEquals(1.8e11, RatioSeams.momentUtilization(180.0, 0.0), 1.0)
        assertTrue(
            "a zero shear capacity must not give an infinity either",
            RatioSeams.shearUtilization(250.0, 0.0).isFinite()
        )
    }

    // ── tank: steel under the tank's own divisor floor ─────────────────────

    @Test
    fun `tank steel at the required area is exactly the limit`() {
        assertEquals(1.0, RatioSeams.tankSteelFit(706.9, 706.9), 0.0)
    }

    @Test
    fun `tank steel one step short of the required area is above the limit`() {
        assertEquals(1.2, RatioSeams.tankSteelFit(840.0, 700.0), 1e-12)
    }

    @Test
    fun `tank steel with no provided area stays finite through its own floor`() {
        assertEquals(7.0e11, RatioSeams.tankSteelFit(700.0, 0.0), 1.0)
    }

    // ── the governing ratio ────────────────────────────────────────────────

    @Test
    fun `the governing ratio is the largest and it carries its own name`() {
        val g = RatioSeams.governing(listOf("Wall steel" to 0.8, "Base steel" to 1.4, "Wall shear" to 0.9))
        assertEquals("Base steel", g?.first)
        assertEquals(1.4, g?.second ?: 0.0, 1e-12)
    }

    @Test
    fun `on a tie the first candidate named governs`() {
        assertEquals(
            "Wall steel",
            RatioSeams.governing(listOf("Wall steel" to 1.1, "Wall shear" to 1.1))?.first
        )
    }

    @Test
    fun `no candidates gives no governing ratio`() {
        assertEquals(null, RatioSeams.governing(emptyList()))
    }

    // ── stress block depth against the balanced depth: K / K_bal, Rn / Rn,bal ──

    @Test
    fun `block depth at the balanced depth is exactly the limit`() {
        assertEquals(1.0, RatioSeams.blockDepthAgainstBalanced(0.186, 0.186), 0.0)
    }

    @Test
    fun `block depth one step past the balanced depth is above the limit`() {
        // 0.186 x 1.4 = 0.2604. The section needs compression steel or a deeper section.
        assertEquals(1.4, RatioSeams.blockDepthAgainstBalanced(0.2604, 0.186), 1e-12)
        assertTrue(
            "past the balanced depth the ratio must read above 1.0",
            RatioSeams.blockDepthAgainstBalanced(0.2604, 0.186) > 1.0
        )
    }

    @Test
    fun `block depth below the balanced depth is below the limit`() {
        assertEquals(0.5, RatioSeams.blockDepthAgainstBalanced(0.093, 0.186), 1e-12)
    }

    @Test
    fun `block depth at twice the balanced depth reads 2 and is not banded`() {
        // 0.186 x 2 = 0.372. A 0.0..1.5 band would have printed this as 150 per cent.
        assertEquals(2.0, RatioSeams.blockDepthAgainstBalanced(0.372, 0.186), 1e-12)
    }

    @Test
    fun `the aci index form is the same quantity under the same name`() {
        // Rn / Rn,bal = 3.5 / 2.5 = 1.4, the same 1.4 the ECP coefficient route gives.
        assertEquals(1.4, RatioSeams.blockDepthAgainstBalanced(3.5, 2.5), 1e-12)
    }

    @Test
    fun `a zero balanced depth gives a finite ratio that cannot read as passing`() {
        val r = RatioSeams.blockDepthAgainstBalanced(0.186, 0.0)
        assertTrue("finite: $r", r.isFinite())
        assertTrue("above the limit: $r", r > 1.0)
    }
}
