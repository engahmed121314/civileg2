package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.FootingRowNotes
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The combined footing's second column is the one the engineer entered, and when it is not entered the design refuses.
 *
 * `calculateFooting` handed `colB` and `colT` to `designCombinedFooting` as BOTH columns and wrote
 * `column2Size = Pair(colB, colT)`, so a combined footing whose two columns differ could not be expressed at all: the
 * page collected one column, the design sized the footing on that one column twice, and the screen and the sheet drew
 * column 1 a second time. A footing sized on the wrong column's dimensions looks exactly like a design, which is why
 * this is refused rather than approximated when the second column is missing.
 *
 * What these tests hold:
 *  - the result carries the entered second column, and the design differs from the equal-columns design wherever
 *    the second column's own projection sets the footing - and is identical to it where the bearing area governs,
 *    which is the design and not a fault, so both branches are asserted;
 *  - a combined design with no second column is a refusal naming it, with nothing behind it to draw, schedule or price;
 *  - an isolated footing, which has no second column, is untouched.
 */
class CombinedFootingSecondColumnTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun combined(
        colB: Double,
        colT: Double,
        col2B: Double?,
        col2T: Double?,
        soil: Double = 250.0
    ) = engine.calculateFooting(
        type = CalculatorEngine.FootingType.COMBINED,
        p = 1500.0, fcu = 25.0, fy = 360.0, soil = soil,
        colB = colB, colT = colT, col2B = col2B, col2T = col2T,
        code = DesignCode.ECP,
        p2 = 1800.0, distance = 3000.0, combinedThickness = 600.0,
        coverMm = 75.0,
        // The combined path refuses a design with no service load; the ECP averaged factor is 1.5.
        serviceLoad1Kn = 1500.0 / 1.5, serviceLoad2Kn = 1800.0 / 1.5
    )

    @Test
    fun `the result carries the second column that was entered`() {
        val r = combined(colB = 300.0, colT = 300.0, col2B = 900.0, col2T = 900.0)
        assertNull("the design must not refuse an entered second column", r.refusalEn)
        assertEquals("column 1 is the column 1 entered", 300.0 to 300.0, r.column1Size)
        assertEquals("column 2 is the column 2 entered", 900.0 to 900.0, r.column2Size)
    }

    @Test
    fun `a second column that differs is not the footing of two equal columns when its own projection sets the length`() {
        // At soil 450 the net bearing pressure is 435 kPa, areaRequired = 2200 x 1.1 / 435 = 5.563 m2 and the area term
        // sqrt(5.563 x 2.5) = 3.729 m falls below minLength, so the second column's own depth and projection set the
        // footing length: 3.927 m for the 900 mm column against 3.873 m for the 300 mm one, which round to 3.95 m and
        // 3.90 m. The threshold is about 407 kPa at these loads, so 450 is clear of the rounding on both sides.
        val sameColumns = combined(colB = 300.0, colT = 300.0, col2B = 300.0, col2T = 300.0, soil = 450.0)
        val bigSecond = combined(colB = 300.0, colT = 300.0, col2B = 900.0, col2T = 900.0, soil = 450.0)
        assertNull("the equal-column design must not refuse", sameColumns.refusalEn)
        assertNull("the 0.9 m second-column design must not refuse", bigSecond.refusalEn)
        val same = Triple(sameColumns.width, sameColumns.length, sameColumns.thickness)
        val bigger = Triple(bigSecond.width, bigSecond.length, bigSecond.thickness)
        assertTrue(
            "a 0.9 m second column under the same load must not produce the footing of a 0.3 m one: $same vs $bigger",
            same != bigger
        )
    }

    @Test
    fun `where the bearing area governs, two different second columns give the same footing, and that is the design`() {
        // At soil 250 the net bearing pressure is 235 kPa, areaRequired = 2200 x 1.1 / 235 = 10.298 m2 and the area
        // term sqrt(10.298 x 2.5) = 5.074 m beats minLength for both, so both designs are the same 5.10 x 2.05 m
        // footing. This branch is asserted, not skipped: the page must not invent a difference where the design has
        // none, and a reader who asks why a 0.9 m second column did not move the plan gets the answer here rather
        // than from a deleted test.
        val sameColumns = combined(colB = 300.0, colT = 300.0, col2B = 300.0, col2T = 300.0)
        val bigSecond = combined(colB = 300.0, colT = 300.0, col2B = 900.0, col2T = 900.0)
        assertNull("the equal-column design must not refuse", sameColumns.refusalEn)
        assertNull("the 0.9 m second-column design must not refuse", bigSecond.refusalEn)
        assertEquals(
            "the bearing area governs at this soil, so both second columns give the same footing",
            Triple(sameColumns.width, sameColumns.length, sameColumns.thickness),
            Triple(bigSecond.width, bigSecond.length, bigSecond.thickness)
        )
    }

    @Test
    fun `a combined design with no second column is refused, and the refusal names it`() {
        val r = combined(colB = 400.0, colT = 400.0, col2B = null, col2T = null)
        val sentence = r.refusalEn
        assertNotNull("the missing second column is a refusal, not a design on column 1", sentence)
        assertTrue(
            "the refusal must name the field the reader has to fill: $sentence",
            sentence!!.contains("second column", ignoreCase = true)
        )
        assertNotNull("the refusal carries its Arabic twin", r.refusalAr)
        assertNull("no second column is stated, and none is invented", r.column2Size)
    }

    @Test
    fun `the refused combined design leaves nothing that can be drawn, scheduled or priced`() {
        val r = combined(colB = 400.0, colT = 400.0, col2B = null, col2T = null)
        assertFalse(r.isSafe)
        assertEquals(0.0, r.width, 0.0)
        assertEquals(0.0, r.length, 0.0)
        assertEquals(0.0, r.thickness, 0.0)
        assertEquals(0.0, r.concreteVolume, 0.0)
        assertEquals(0.0, r.steelWeight, 0.0)
        assertEquals(0, r.barsX)
        assertEquals(0, r.barsY)
        assertTrue(
            "a refusal owes no schedule sentence: nothing behind it is drawn or priced",
            FootingRowNotes.forResult(r).isEmpty()
        )
    }

    @Test
    fun `a zero second column is refused the same way as a missing one`() {
        val r = combined(colB = 400.0, colT = 400.0, col2B = 0.0, col2T = 400.0)
        assertNotNull(r.refusalEn)
        assertNull(r.column2Size)
    }

    @Test
    fun `an isolated footing states no second column and is not refused`() {
        val r = engine.calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED,
            p = 1200.0, ps = 800.0, fcu = 25.0, fy = 360.0, soil = 200.0,
            colB = 400.0, colT = 400.0, code = DesignCode.ECP, coverMm = 50.0
        )
        assertNull("an isolated footing designs as it did before this argument existed", r.refusalEn)
        assertEquals(400.0 to 400.0, r.column1Size)
        assertNull("there is no second column, and none is copied from the first", r.column2Size)
    }
}
