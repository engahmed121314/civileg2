package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A circular column is designed on its own section, and the app says what it was designed on.
 *
 * This engine used to have no circular P-M interaction. A circle was designed as the square of equal gross area, which
 * at the same steel carries more moment than the circle does, so the approximation did not fail safe; the shape was then
 * refused outright. It now forms the capacity on the ring: CircularSectionPm integrates the compression block across the
 * circle's width and places the bars where they actually sit, and the number pinned below is that model's.
 *
 * The square stand-in reads about 29 per cent above the ring on the same steel, so a page printing the square's number is
 * not a conservative page - it is an unsafe one. The refusal that remains is the one the model itself raises, for a
 * capacity it cannot form.
 */
class ColumnCircularSectionTest {

    private fun design(circular: Boolean, code: DesignCode = DesignCode.ECP, heightM: Double = 3.0) =
        testCalculatorEngine().designColumn(
            width = 400.0, depth = 400.0, pu = 1500.0, mx = 0.0, my = 0.0,
            fcu = 30.0, fy = 360.0, code = code, isCircular = circular,
            clearHeight = heightM * 1000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
        )

    /** 400 mm circle, 8 Dia 16 on its ring, fcu 30, fy 420, the axial load the capacity is asked at. */
    private fun designRing(pu: Double) = testCalculatorEngine().designColumn(
        width = 400.0, depth = 400.0, pu = pu, mx = 0.0, my = 0.0,
        fcu = 30.0, fy = 420.0, code = DesignCode.ECP, isCircular = true,
        clearHeight = 3000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0,
        preferredDiameter = 16, manualNumBars = 8
    )

    @Test
    fun `a circular column is designed on its own ring, and the card prints its DESIGN moment, not the nominal one`() {
        val round = designRing(pu = 1000.0)
        assertEquals("the shape is the one entered", "CIRCULAR", round.columnType)
        assertTrue(
            "the section is designed, not refused: ${round.safetyChecks.map { it.name }}",
            round.safetyChecks.none { it.name == "Circular section" }
        )
        assertTrue("a moment capacity is formed", round.mxCapacity > 0.0)
        // Two numbers live here and this test holds the DESIGN one. 110.6 kN.m is the model's NOMINAL moment at a
        // nominal axial of 1000 kN, with the ring at a bar-centre cover of 50 mm and phi = 1 - that is
        // CircularSectionPmTest's number and it stays there. The card is compared against Mu, so what it must print is
        // the design moment: phi x Mn at the nominal axial that corresponds to Pu, which is what the engine forms when
        // it brackets the curve at Pu / phi. The band is 10 per cent around the value the engine produced when this was
        // written; the pinned figure is the artifact's, and a change to it is a change to the model, not to a rounding.
        assertEquals("the DESIGN moment at Pu 1000, not the nominal 110.6", 84.76, round.mxCapacity, 84.76 * 0.10)
        assertTrue(
            "a design moment at Pu must sit below the model's nominal moment at Pu, which is 110.6: ${round.mxCapacity}",
            round.mxCapacity < 110.6
        )
        val steelArea = 8.0 * Math.PI * 16.0 * 16.0 / 4.0
        val fc = 0.67 * 30.0 / 1.5
        val fs = 420.0 / 1.15
        val side = Math.sqrt(Math.PI * 400.0 * 400.0 / 4.0)
        val a = steelArea * fs / (fc * side)
        val z = minOf(0.95 * (side - 50.0), (side - 50.0) - a / 2.0)
        val equalAreaSquare = steelArea * fs * z / 1e6
        assertTrue(
            "the page must not print the square's number: ${"%.1f".format(round.mxCapacity)} against the square's " +
                "%.1f".format(equalAreaSquare),
            round.mxCapacity < equalAreaSquare * 0.90
        )
    }

    @Test
    fun `the curve the page draws is the ring's, and it says where it came from`() {
        val round = designRing(pu = 1000.0)
        assertTrue("a curve is drawn for a circle", !round.pmCurves.isEmpty)
        assertTrue(
            "and its basis names the circle: ${round.pmCurves.basis}",
            round.pmCurves.basis.contains("circular", ignoreCase = true)
        )
    }

    @Test
    fun `a circular ACI column's slenderness uses the circle's radius of gyration`() {
        // D/4 = 75 mm for a 300 mm circle, against the rectangle's 300/sqrt(12) = 86.60: on a 1.80 m unbraced length
        // with k = 1.0 that is 24.0 against 20.8, and the band decides whether a second-order moment is applied at all.
        // The slenderness is the circle's own, and it is reported on the result.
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
        assertEquals(0.48, square.concreteVolume, 1e-6)
        // Both are designed now, and the circle's volume is its own area times its length - pi/4 of the square of the
        // same width. That ratio is the check that the circle is priced on a circle: an earlier version of this test
        // asserted the circle reported nothing, which was true only while the section was refused.
        assertEquals("the circle is priced on its own area", square.concreteVolume * Math.PI / 4.0, round.concreteVolume, 1e-6)
        assertTrue("and it is the smaller column", round.concreteVolume < square.concreteVolume)
    }
}
