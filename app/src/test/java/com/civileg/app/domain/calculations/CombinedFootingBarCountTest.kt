package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import kotlin.math.ceil
import kotlin.math.floor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The combined footing's fallback count is the spaces across the clear width plus one, not the full width rounded up.
 *
 * When the engine states a count, that number is printed and nothing recomputes it. When it states only a spacing, the
 * count is derived, and it used to be ceil(width / spacing) - spaces across the FULL width, rounded up - so it was long
 * by one wherever the fraction was small and short wherever the cover mattered. A count the report prices and a bank
 * reads has to be the bars that are placed: floor((width - 2 cover) / spacing) + 1, the expression the sheet draws with
 * and the isolated path reports.
 */
class CombinedFootingBarCountTest {

    private fun combined(code: DesignCode) = CalculatorEngine(mockk(relaxed = true)).calculateFooting(
        type = CalculatorEngine.FootingType.COMBINED,
        p = 1200.0, fcu = 30.0, fy = 420.0, soil = 200.0, colB = 400.0, colT = 400.0,
        code = code, p2 = 1200.0, distance = 4000.0, combinedThickness = 600.0,
        coverMm = if (code == DesignCode.ECP) 75.0 else null
    )

    /**
     * The rule, written here independently of the app: the spaces across the clear width, plus one.
     *
     * The tolerance is the point. An exact division does not always land on its own answer in a double, and this test
     * was red on 1800 mm at 900/7 because the two copies of the expression resolved 13.999999999999998 differently -
     * one to 13 and one to 14, so the same footing answered 14 bars in the drawing and 15 in the report. Both sides
     * now carry the same relative tolerance, and the case below pins it.
     */
    private fun barsAcross(dimensionMm: Double, coverMm: Double, spacingMm: Double): Int {
        val spaces = (dimensionMm - 2.0 * coverMm) / spacingMm
        return floor(spaces + 1e-9 * maxOf(1.0, spaces)).toInt().coerceAtLeast(1) + 1
    }

    /**
     * An exact division resolves to its own answer: 1800 mm of clear width at 900/7 mm is fourteen spaces and fifteen
     * bars, and a count of 14 here would be floating point deciding a quantity the report prices.
     */
    @Test
    fun `an exact division is not lost to the last bit`() {
        val spacing = 900.0 / 7.0
        assertEquals("1800 / (900/7) is fourteen spaces, not thirteen", 15, barsAcross(1950.0, 75.0, spacing))
        // And the same rule on a case that is not exact, so the tolerance cannot be doing the counting: 2250 clear at
        // 175 is 12.857 spaces, thirteen bars.
        assertEquals(13, barsAcross(2400.0, 75.0, 175.0))
    }

    @Test
    fun `the derived count is the spaces across the clear width plus one`() {
        for (code in listOf(DesignCode.ECP, DesignCode.SBC, DesignCode.ACI)) {
            val r = combined(code)
            val spacing = r.reinforcementBottom.spacing
            if (spacing <= 0.0 || r.coverMm <= 0.0) continue
            assertEquals(
                "X: ${r.width} mm at ${spacing} mm with ${r.coverMm} mm cover ($code)",
                barsAcross(r.width, r.coverMm, spacing), r.barsX
            )
            assertEquals(
                "Y: ${r.length} mm at ${spacing} mm with ${r.coverMm} mm cover ($code)",
                barsAcross(r.length, r.coverMm, spacing), r.barsY
            )
        }
    }

    /**
     * The combined footing's transverse row, which is spread over the LENGTH - the opposite of the isolated pad.
     *
     * The same field means two different things on the two pages: on an isolated footing `transverseBottom` comes from
     * `secondaryReinforcement` and its bars run across the width, while on a combined footing they are spread along the
     * length. A loop that asserts one of those on both paths is wrong on one of them, which is why this test lives here
     * and the isolated one stays in FootingBarCountTest comparing the width.
     */
    @Test
    fun `the combined transverse row counts the spaces along the length plus one`() {
        for (code in listOf(DesignCode.ECP, DesignCode.SBC, DesignCode.ACI)) {
            val r = combined(code)
            val t = r.transverseBottom ?: continue
            if (t.spacing <= 0.0 || r.coverMm <= 0.0) continue
            assertEquals(
                "transverse: ${r.length} mm at ${t.spacing} mm with ${r.coverMm} mm cover ($code)",
                barsAcross(r.length, r.coverMm, t.spacing), t.numBars
            )
        }
    }

    /**
     * Where the old expression and the corrected one part company, recorded so the change is not mistaken for a no-op:
     * a 2400 mm width at 175 mm spacing with 75 mm cover is 14 bars the old way and 13 the new way.
     */
    @Test
    fun `the old expression was long on a width the spacing does not divide`() {
        val width = 2400.0
        val spacing = 175.0
        val cover = 75.0
        assertEquals("the old expression counted the spaces over the full width", 14, ceil(width / spacing).toInt())
        assertEquals("the bars placed across the clear width", 13, floor((width - 2.0 * cover) / spacing).toInt() + 1)
        assertTrue("the two expressions differ on this width", ceil(width / spacing).toInt() != barsAcross(width, cover, spacing))
    }
}
