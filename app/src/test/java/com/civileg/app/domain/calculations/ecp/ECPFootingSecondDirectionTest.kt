package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max

/**
 * The isolated footing's second direction is designed, carried and printed as its own selection, not replaced by a fraction of the
 * first.
 *
 * What the clause requires: ECP 203 6-7-1 item 2, on the full section b x t, at least the larger of the section ratio (0.25% for
 * mild steel, 0.15% for high-grade deformed bars at fcu <= 30, 0.18% at fcu >= 40) and 5 phi 12 per metre. At fcu 30, fy 400,
 * t = 600 that is max(0.0015 x 1000 x 600, 565.4867) = 900 mm2/m, in every direction.
 *
 * What the engine computes: reinfX and reinfY, each on its own moment and its own effective depth, both in the verdict, and each with
 * asMin = max(Eq 4-9's form on b x d, 6-7-1 item 2 on b x t). At these inputs the Eq 4-9 form governs and is well above the 900.
 *
 * What it used to print: the result carried only the larger of the two, and the calculation notes printed "Distribution: 20% of
 * main" - 0.20 x 1676 = 335 mm2/m against the 900 the clause requires in that direction, below even the 565.5 floor, on a sheet
 * that read safe. That line is gone; the second direction is carried as its own selection and named on the sheet.
 *
 * The two directions can never be numerically identical in this engine: the layout puts the short direction in the lower layer, so
 * d_x = t - cover - dia/2 and d_y = t - cover - 1.5 dia, and the second direction always carries the smaller effective depth. The
 * test below pins that ordering rather than a case of equality that cannot occur.
 */
class ECPFootingSecondDirectionTest {
    private val footing = ECPFooting()

    private fun design(mx: Double = 0.0, my: Double = 0.0) = footing.designIsolatedFooting(
        30.0, 400.0, 400.0, 400.0, 1500.0, mx, my, 200.0, 600.0,
        LoadCombination.DEAD_LIVE, BoundaryConstraints()
    )

    @Test
    fun `the second direction is not less than the clause minimum`() {
        val r = design()
        val sec = r.reinforcementSecondary
        assertNotNull("the result carries no second direction", sec)
        val clauseMin = max(0.0015 * 1000.0 * 600.0, 565.4867)
        assertEquals(900.0, clauseMin, 1e-6)
        assertTrue(
            "the second direction provides ${sec!!.astProvided} mm2/m against the $clauseMin the clause requires",
            sec.astProvided >= clauseMin
        )
    }

    @Test
    fun `the result carries both directions and the second is the smaller`() {
        val r = design()
        val sec = r.reinforcementSecondary!!
        assertTrue(
            "main ${r.reinforcement.astRequired} is not above the second direction ${sec.astRequired}: the result is not carrying two",
            r.reinforcement.astRequired > sec.astRequired
        )
    }

    @Test
    fun `no distribution note is printed and the second direction is named`() {
        val r = design()
        assertTrue("a distribution note is still printed: ${r.codeNotes}", r.codeNotes.none { it.contains("Distribution") })
        assertTrue("the sheet does not name the second direction: ${r.codeNotes}", r.codeNotes.any { it.contains("Second direction") })
    }

    @Test
    fun `the second direction is floored at the section-area rule at two fcu levels`() {
        // The floor the clause puts on the full section, at two fcu levels whose ratio differs (0.0015 up to 30, then linear to 0.18%
        // at 40). This is a floor, not a claim about which rule binds: at fy 400 the Eq 4-9 form on b x d is the larger of the two and
        // governs, which is why the values sit above it.
        val t = 600.0
        val r25 = ECP2025FootingRules.minSteelSectionRatio(25.0, 400.0)
        val r35 = ECP2025FootingRules.minSteelSectionRatio(35.0, 400.0)
        assertTrue("the section ratio does not change between fcu 25 and 35", r35 > r25)
        for ((fcu, ratio) in listOf(25.0 to r25, 35.0 to r35)) {
            val r = footing.designIsolatedFooting(
                fcu, 400.0, 400.0, 400.0, 1500.0, 0.0, 0.0, 200.0, t,
                LoadCombination.DEAD_LIVE, BoundaryConstraints()
            )
            val sec = r.reinforcementSecondary!!
            val floor = max(ratio * 1000.0 * t, ECP2025FootingRules.MIN_BARS_AS_PER_M)
            assertTrue(
                "at fcu $fcu the second direction provides ${sec.astProvided} mm2/m against the $floor the clause requires",
                sec.astProvided >= floor
            )
        }
    }

    @Test
    fun `an eccentric footing keeps both directions and neither below the minimum`() {
        val r = design(mx = 120.0)
        val sec = r.reinforcementSecondary!!
        val clauseMin = max(0.0015 * 1000.0 * 600.0, 565.4867)
        assertTrue("main below the clause minimum", r.reinforcement.astProvided >= clauseMin)
        assertTrue("second direction below the clause minimum", sec.astProvided >= clauseMin)
    }
}
