package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import kotlin.math.PI
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Eq 4-12-a forms Ac from the concrete area of the section. For a circular section that area is pi D^2 / 4,
 * not D x D, and both uses of the equation - the capacity it gives and the steel it demands - take their area from it.
 *
 * These are hand numbers, not engine numbers: the arithmetic is in each case, so a reader can repeat it.
 */
class ECPCircularAxialAreaTest {

    private val column = ECPColumn(40.0)

    /**
     * The minimum of 6-4-7 (أ) on a 600 mm circle, its own assertion.
     *
     * Hand: the concrete section is pi x 300 squared = 282 743.34 mm2, and 0.80 per cent of it is 2 261.95 mm2. On the
     * square around the circle the same percentage was 2 880 mm2, so this boundary is the one the basis change moved,
     * and it is asserted here rather than read off the steel figure it produces.
     */
    @Test
    fun `the 6-4-7 minimum on a 600 circle is zero point eight per cent of the circle`() {
        val d = 600.0
        val concrete = PI * d * d / 4.0
        val minimum = 0.008 * concrete
        assertEquals("pi x 300 squared", 282743.34, concrete, 0.01)
        assertEquals("0.80 per cent of it", 2261.95, minimum, 0.01)
    }

    /**
     * The design at a load the minimum governs, with every number in the case formed by hand.
     *
     * 500 kN is chosen so the clause floor governs: at the 1 000 kN this case used to carry, the P-M loop could stop
     * above the minimum and the arrangement would stop being hand-checkable. The arrangement is the engine's published
     * rule applied by hand - the smallest diameter whose even bar count fits the 12-bar circular limit:
     *   16 mm: ceil(2 261.95 / 201.06) = 12 bars, even, and 12 is the limit, so twelve 16 mm bars.
     *   12 mm would need ceil(2 261.95 / 113.10) = 20, above the limit.
     * Capacity is Eq 4-12-a on that steel and the circle:
     *   0.35 x 30 x (282 743.34 - 2 412.74) = 2 943 471 N; 0.67 x 420 x 2 412.74 = 679 146 N; total 3 622 617 N.
     *   utilization = 500 / 3 622.62 = 0.13802.
     * On D x D the same steel would give 4 433.81 kN and 0.11277 - the number this test exists to keep out.
     */
    @Test
    fun `a 600 circle at the clause floor takes twelve 16 mm bars and the circle's capacity`() {
        val r = column.calculateReinforcement(30.0, 420.0, 600.0, 600.0, 500.0, 0.0, 0.0, LoadCombination.DEAD_LIVE, true)
        assertEquals("twelve 16 mm bars, by the arrangement rule", 2412.74, r.astProvided, 0.01)
        assertEquals("16 mm", 16.0, r.reinforcementResult.barDiameter, 0.0)
        assertEquals("twelve bars", 12, r.reinforcementResult.numberOfBars)
        // The result carries no capacity field, so the capacity is asserted through the ratio it is divided into:
        // 500 kN against the 3 622.62 kN Eq 4-12-a gives on the circle at that steel.
        assertEquals(0.13802, r.utilizationRatio, 0.0005)
    }

    /**
     * A case above the minimum, so the arrangement is chosen by strength rather than by the clause floor - a test that
     * only ever exercises the minimum is how the old pin went stale. The required area is not pasted in: it is read
     * from the result, and the arrangement rule is applied to it here, so this pins the rule rather than the engine.
     */
    @Test
    fun `above the minimum the arrangement follows the same rule at the steel the strength asks for`() {
        val r = column.calculateReinforcement(30.0, 420.0, 600.0, 600.0, 3800.0, 0.0, 0.0, LoadCombination.DEAD_LIVE, true)
        val minimum = 0.008 * PI * 600.0 * 600.0 / 4.0
        assertTrue("the strength governs here, not the floor: ${r.astRequired} against $minimum",
            r.astRequired > minimum + 1.0)
        val bars = listOf(12.0, 16.0, 20.0, 22.0, 25.0)
        val minBars = 6
        fun evenCount(dia: Double): Int {
            val n = kotlin.math.ceil(r.astRequired / (PI * dia * dia / 4.0)).toInt().coerceAtLeast(minBars)
            return if (n % 2 == 0) n else n + 1
        }
        val chosen = bars.first { evenCount(it) <= 12 }
        assertEquals("the smallest diameter whose even count fits twelve bars", chosen, r.reinforcementResult.barDiameter, 0.0)
        assertEquals("that count", evenCount(chosen), r.reinforcementResult.numberOfBars)
        assertEquals("and the area it provides", evenCount(chosen) * PI * chosen * chosen / 4.0, r.astProvided, 0.01)
    }

    @Test
    fun `the axial steel Eq 4-12-a demands is formed on the same area`() {
        val r = column.calculateReinforcement(30.0, 420.0, 300.0, 300.0, 1000.0, 0.0, 0.0, LoadCombination.DEAD_LIVE, true)
        // Hand: Ac = pi x 150^2 = 70 685.83 mm2; 0.35 x 30 x 70 685.83 = 742 201 N. Each mm2 of steel adds
        //       0.67 x 420 - 0.35 x 30 = 270.9 N, so As = (1 000 000 - 742 201) / 270.9 = 951.64 mm2.
        // On D x D the demand would be 203 mm2, and the column would be built with a fifth of the steel it needs.
        assertEquals(951.64, r.astRequired, 1.0)
        assertTrue(
            "the axial demand is reported as the governing one: ${r.codeNotes}",
            r.codeNotes.any { it.contains("axial load needs As") }
        )
    }

    @Test
    fun `a rectangular section's axial capacity does not move`() {
        // The fix must not touch the rectangular path: axialDepthMm is the depth there, so the capacity is the one the
        // equation gave before it. Hand: Ac = 600 x 600 = 360 000; As = 3 216.99 (sixteen 16 mm bars); Ac - As = 356 783.01;
        //       0.35 x 30 x 356 783.01 = 3 746 222 N; 0.67 x 420 x 3 216.99 = 905 261 N; total 4 651 483 N = 4651.48 kN;
        //       1000 / 4651.48 = 0.21498.
        val r = column.calculateReinforcement(30.0, 420.0, 600.0, 600.0, 1000.0, 0.0, 0.0, LoadCombination.DEAD_LIVE, false)
        assertEquals(3216.99, r.astProvided, 0.5)
        assertEquals(0.21498, r.utilizationRatio, 0.0005)
    }
}
