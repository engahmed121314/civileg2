package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A circular column is designed on its circle, not on a square of the same width.
 *
 * The engine has always had the branch; the page had no control that could set it, so every design the page produced
 * was rectangular. These are the numbers the new shape control reaches: the gross area, the volume and the bar layout
 * of a circle, against the square that used to be designed in its place.
 */
class ColumnCircularSectionTest {

    private fun design(circular: Boolean) = testCalculatorEngine().designColumn(
        width = 400.0, depth = 400.0, pu = 1500.0, mx = 0.0, my = 0.0,
        fcu = 30.0, fy = 360.0, code = DesignCode.ECP, isCircular = circular,
        clearHeight = 3000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
    )

    @Test
    fun `a circular column is designed on pi d squared over four`() {
        val round = design(true)
        // Designable, in the column result's own vocabulary: safe, with steel. There is no refusal path on a column.
        assertTrue(
            "a circular column on a 3 m clear height is designable: safe ${round.isSafe}, steel ${round.reinforcementArea} mm2",
            round.isSafe && round.reinforcementArea > 0.0
        )
        assertEquals("CIRCULAR", round.columnType)
        // pi x 400^2 / 4 x 3000 mm, in m3.
        assertEquals(Math.PI * 400.0 * 400.0 / 4.0 * 3000.0 / 1e9, round.concreteVolume, 1e-6)
    }

    @Test
    fun `a circular ACI column's slenderness uses the circle's radius of gyration`() {
        // D/4 = 75 mm for a 300 mm circle, against the rectangle's 300/sqrt(12) = 86.60. On a 1.80 m unbraced length
        // with k = 1.0 that is 24.0 against 20.8: the circle is slender where the rectangle's form says short, and the
        // band decides whether a second-order moment is applied at all.
        val r = testCalculatorEngine().designColumn(
            width = 300.0, depth = 300.0, pu = 800.0, mx = 0.0, my = 0.0,
            fcu = 30.0, fy = 420.0, code = DesignCode.ACI, isCircular = true,
            clearHeight = 1800.0, bracing = ColumnBracing.Braced
        )
        assertEquals(1800.0 / 75.0, r.slenderness!!, 1e-6)
        assertTrue("the band follows the ratio", r.isSlender)
    }

    @Test
    fun `the square of the same width is a different column`() {
        val round = design(true)
        val square = design(false)
        assertEquals("RECTANGULAR", square.columnType)
        // A square of side D holds pi/4 more concrete than the circle inscribed in it: 21.5 per cent.
        assertEquals(0.48, square.concreteVolume, 1e-6)
        assertEquals(Math.PI / 4.0, round.concreteVolume / square.concreteVolume, 1e-6)
        assertTrue(
            "the circle is the smaller column, and its design is not the square's",
            round.concreteVolume < square.concreteVolume
        )
    }
}
