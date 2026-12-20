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

    private fun barsAcross(dimensionMm: Double, coverMm: Double, spacingMm: Double): Int =
        floor((dimensionMm - 2.0 * coverMm) / spacingMm).toInt().coerceAtLeast(1) + 1

    @Test
    fun `the derived count is the spaces across the clear width plus one`() {
        for (code in listOf(DesignCode.ECP, DesignCode.SBC, DesignCode.ACI)) {
            val r = combined(code)
            val spacing = r.reinforcement.spacing
            if (spacing <= 0.0 || r.coverMm <= 0.0) continue
            assertEquals(
                "X: ${r.requiredWidth} mm at ${spacing} mm with ${r.coverMm} mm cover ($code)",
                barsAcross(r.requiredWidth, r.coverMm, spacing), r.barsX
            )
            assertEquals(
                "Y: ${r.requiredLength} mm at ${spacing} mm with ${r.coverMm} mm cover ($code)",
                barsAcross(r.requiredLength, r.coverMm, spacing), r.barsY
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
