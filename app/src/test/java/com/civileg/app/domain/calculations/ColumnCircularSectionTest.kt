package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.PI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A circular column is designed on its own section.
 *
 * It used to be refused by name on every code, because the engine had no circular P-M interaction and the equal-area
 * square it used before that does not fail safe. The refusal is gone: the capacity comes from the circle's own diagram -
 * the compression segment, the bars on the ring and strain compatibility between them. What is pinned here is that the
 * shape is designed on all three codes, that the numbers behind it are formed, and that nothing on the result still
 * carries the shape refusal.
 */
class ColumnCircularSectionTest {

    private fun design(circular: Boolean, code: DesignCode = DesignCode.ECP, heightM: Double = 3.0) =
        testCalculatorEngine().designColumn(
            width = 400.0, depth = 400.0, pu = 1500.0, mx = 0.0, my = 0.0,
            fcu = 30.0, fy = 360.0, code = code, isCircular = circular,
            clearHeight = heightM * 1000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
        )

    @Test
    fun `a circular column is designed on every code, and no shape refusal is left on the result`() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val round = design(true, code)
            assertEquals("$code: the shape is the one entered", "CIRCULAR", round.columnType)
            assertTrue(
                "$code: the shape refusal must be gone: ${round.safetyChecks.map { it.name }}",
                round.safetyChecks.none { it.name == "Circular section" }
            )
            assertTrue("$code: a moment capacity is formed", round.mxCapacity > 0.0)
            assertTrue("$code: the steel behind it is a number", round.astRequiredMm2 > 0.0)
            assertTrue("$code: the section is priced", round.concreteVolume > 0.0)
            assertFalse("$code: the curve is drawn, not empty", round.pmCurves.isEmpty)
        }
    }

    @Test
    fun `the moment capacity is the circle's own, and its basis says it is the ring`() {
        val round = design(true)
        assertTrue(
            "the basis names the ring: ${round.momentBasisNote}",
            round.momentBasisNote.orEmpty().contains("ring")
        )
        assertFalse(
            "and does not claim half the steel on each face: ${round.momentBasisNote}",
            round.momentBasisNote.orEmpty().contains("Half of the steel")
        )
    }

    @Test
    fun `a circular ACI column's slenderness uses the circle's radius of gyration`() {
        // D/4 = 75 mm for a 300 mm circle, against the rectangle's 300/sqrt(12) = 86.60: on a 1.80 m unbraced length
        // with k = 1.0 that is 24.0 against 20.8, and the band decides whether a second-order moment is applied at all.
        val r = testCalculatorEngine().designColumn(
            width = 300.0, depth = 300.0, pu = 800.0, mx = 0.0, my = 0.0,
            fcu = 30.0, fy = 420.0, code = DesignCode.ACI, isCircular = true,
            clearHeight = 1800.0, bracing = ColumnBracing.Braced
        )
        assertEquals(1800.0 / 75.0, r.slenderness!!, 1e-6)
        assertTrue("the band follows the ratio", r.isSlender)
    }

    @Test
    fun `the square of the same width is a different column, and the circle is pi over four of its volume`() {
        val round = design(true)
        val square = design(false)
        assertEquals("RECTANGULAR", square.columnType)
        assertEquals(0.48, square.concreteVolume, 1e-6)
        // 400 mm over 3 m. The circle is pi/4 of the square, now that it is priced on its own section instead of being
        // refused and priced at nothing: 0.48 x pi/4 = 0.3769911 m3.
        assertEquals(PI / 4.0 * 0.48, round.concreteVolume, 1e-6)
        assertTrue(round.concreteVolume < square.concreteVolume)
    }
}
