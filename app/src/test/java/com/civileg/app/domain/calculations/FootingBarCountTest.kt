package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import io.mockk.mockk
import kotlin.math.ceil
import kotlin.math.floor
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A bar count is the number of spaces across the clear width plus one, in both directions.
 *
 * The report counted spaces and rounded them up - ceil((dimension - 100) / spacing) - and deducted a hard-coded 100 mm
 * for a 50 mm cover rather than the design's own. On the footing that found this, a 2050 x 3150 pad at 111 mm with
 * 25 mm cover, it answered 18 bars in X where the drawing shows 19, so the report a bank reads was short a bar
 * against the sheet the same page printed. Y came out right in the same expression, which is why this was invisible:
 * ceil(27.48) happens to equal the true count of 28, the rounding error cancelling the missing bar.
 */
class FootingBarCountTest {

    private fun footing(coverMm: Double) = CalculatorEngine(mockk(relaxed = true)).calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, fcu = 25.0, fy = 360.0, soil = 150.0,
        colB = 400.0, colT = 400.0, code = DesignCode.ECP, ps = 900.0,
        coverMm = coverMm
    )

    /** The count the sheet draws with, computed from the result's own numbers. */
    private fun barsAcross(dimensionMm: Double, coverMm: Double, spacingMm: Double): Int =
        maxOf(5, floor((dimensionMm - 2.0 * coverMm) / spacingMm).toInt() + 1)

    @Test
    fun `both directions count the spaces across the clear width plus one`() {
        for (cover in listOf(25.0, 50.0, 75.0)) {
            val r = footing(cover)
            // FootingResult.reinforcementBottom is a ReinforcementBar (CalculatorEngine.kt:455); its spacing is
            // ReinforcementBar.spacing (CalculatorEngine.kt:149).
            val spacing = r.reinforcementBottom.spacing
            if (spacing <= 0.0) continue
            // FootingResult carries width, length and coverMm (CalculatorEngine.kt:451, :509). It does NOT carry the
            // design's requiredWidth/requiredLength - those are on FootingDesignResult (FootingDesign.kt:118-119), which
            // is the input to forDesign, not the result this test reads.
            assertEquals(
                "X: ${r.width} mm at ${spacing} mm with ${r.coverMm} mm cover",
                barsAcross(r.width, r.coverMm, spacing), r.barsX
            )
            // Y is the transverse row, and its spacing is its own: `transverseBottom` is built with numBars and no
            // spacing, so before the production fix it carried 0.0 and this loop asserted the longitudinal row's number
            // against the transverse count. Two rows, two spacings, and the premise that one serves both was wrong.
            val transverseSpacing = r.transverseBottom?.spacing ?: 0.0
            if (transverseSpacing <= 0.0) continue
            assertEquals(
                "Y: ${r.length} mm at ${transverseSpacing} mm with ${r.coverMm} mm cover",
                barsAcross(r.length, r.coverMm, transverseSpacing), r.barsY
            )
        }
    }

    /**
     * The transverse row is a count too, and it carried the same expression.
     *
     * CalculatorEngine's `transverseBottom` was max(5, ceil((res.requiredWidth - 100.0) / it.spacing)) - spaces across
     * the full width, rounded up, with a hard-coded 100 mm for a cover the design may not use - so the second
     * direction's row was short or long depending on the fraction, on a row the schedule prices.
     */
    @Test
    fun `the transverse row counts the spaces across the clear width plus one`() {
        for (cover in listOf(25.0, 50.0, 75.0)) {
            val r = footing(cover)
            // FootingResult.transverseBottom is a nullable ReinforcementBar (CalculatorEngine.kt:474); ReinforcementBar
            // carries numBars and spacing (CalculatorEngine.kt:147-149).
            val t = r.transverseBottom ?: continue
            if (t.spacing <= 0.0) continue
            // The transverse spacing is spread over the LENGTH, not the width: this loop compared barsAcross(width)
            // against a row spread over the length, so the moment the row carried a real spacing it would fail on the
            // same wrong premise the loop above carried.
            assertEquals(
                "transverse: ${r.length} mm at ${t.spacing} mm with ${r.coverMm} mm cover",
                barsAcross(r.length, r.coverMm, t.spacing), t.numBars
            )
        }
    }

    /** The old transverse expression, recorded as arithmetic so the change is not mistaken for a no-op. */
    @Test
    fun `the old transverse expression counted the spaces over the full width`() {
        val width = 2050.0
        val spacing = 111.0
        val cover = 25.0
        assertEquals("the old expression", 18, ceil((width - 100.0) / spacing).toInt())
        assertEquals("the bars that fit across the clear width", 19, floor((width - 2.0 * cover) / spacing).toInt() + 1)
    }

    /**
     * The case that found it, recorded as arithmetic so the coincidence is kept rather than rediscovered: on this pad
     * the old expression was short in X and right in Y, and both facts are the same expression.
     */
    @Test
    fun `the old expression was short in X and right in Y by coincidence`() {
        val width = 2050.0
        val length = 3150.0
        val spacing = 111.0
        val cover = 25.0

        // X: 17.57 spaces round up to 18, which is the number of spaces and one short of the bars.
        assertEquals("the old expression counted the spaces in X", 18, ceil((width - 100.0) / spacing).toInt())
        assertEquals("the bars placed across X", 19, floor((width - 2.0 * cover) / spacing).toInt() + 1)

        // Y: 27.48 spaces round up to 28, and 28 is also the bar count - the coincidence.
        assertEquals("the old expression was right in Y", 28, ceil((length - 100.0) / spacing).toInt())
        assertEquals("the bars placed across Y", 28, floor((length - 2.0 * cover) / spacing).toInt() + 1)
    }
}
