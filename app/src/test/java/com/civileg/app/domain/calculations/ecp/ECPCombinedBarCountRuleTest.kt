package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ONE RULE for a combined-footing bar count: [ECPCombinedFooting.barCountForSpacingBand].
 *
 * n bars leave n - 1 clear gaps between the cover lines, so the spacing is (width - 2*cover) / (n - 1) and the count that
 * keeps a bar from being spaced wider than maxSpacing is ceil(clear / maxSpacing) + 1. The count is the larger of that and the
 * count the required area needs, and it is never lowered.
 *
 * The two branches this replaced disagreed with each other: line 610 rounded up with ceil(...) while line 613 rounded DOWN
 * with floor(clear / minSpacing) + 1, which cut the steel below As,required so the bars would fit. On a 2300 mm wide footing
 * (2150 mm clear) an area of 6156 mm2 needs 40 D14; the floor branch answered 22 D14 = 3386 mm2 and dropped 45% of the steel.
 */
class ECPCombinedBarCountRuleTest {

    private val cover = ECPCombinedFooting.MIN_COVER

    /** D14, the diameter of the ECP hand-check case: pi * 7^2. */
    private fun d14Area(): Double = Math.PI * 7.0 * 7.0

    @Test
    fun `the count never spaces bars wider than the maximum spacing`() {
        // 2300 mm width, 75 mm cover each side -> 2150 mm clear. An area of 600 mm2 needs 4 D14; keeping the spacing at or
        // under 200 mm needs ceil(2150 / 200) + 1 = 12 bars, and that is what the rule returns.
        val n = ECPCombinedFooting.barCountForSpacingBand(2300.0, 600.0, d14Area(), 100.0, 200.0)
        assertEquals(12, n)
        val spacing = (2300.0 - 2 * cover) / (n - 1)
        assertTrue("spacing $spacing mm must not exceed the 200 mm maximum", spacing <= 200.0 + 1e-9)
    }

    @Test
    fun `the count is raised and never lowered, so the steel never falls below the area required`() {
        // Same 2300 mm width, As,required 6156 mm2 = 40 D14. The old floor branch returned floor(2150 / 100) + 1 = 22 bars
        // (3386 mm2). The rule returns 40 and the tighter spacing is left to be reported, not designed away by cutting bars.
        val required = 6156.0
        val n = ECPCombinedFooting.barCountForSpacingBand(2300.0, required, d14Area(), 100.0, 200.0)
        assertEquals(40, n)
        assertTrue("provided area must cover the required area", n * d14Area() >= required)
        val spacing = (2300.0 - 2 * cover) / (n - 1)
        assertTrue("a spacing tighter than 100 mm is the fit problem the caller reports", spacing < 100.0)
    }

    @Test
    fun `one rule holds across widths and areas`() {
        for (width in listOf(1200.0, 1800.0, 2300.0, 3150.0, 4000.0, 7850.0)) {
            for (area in listOf(600.0, 3000.0, 9000.0, 18000.0)) {
                val n = ECPCombinedFooting.barCountForSpacingBand(width, area, d14Area(), 100.0, 200.0)
                val clear = width - 2 * cover
                val spacing = clear / (n - 1)
                assertTrue("width $width, area $area: spacing $spacing mm exceeds 200 mm", spacing <= 200.0 + 1e-9)
                assertTrue(
                    "width $width, area $area: $n bars is below the area count",
                    n >= Math.ceil(area / d14Area()).toInt()
                )
            }
        }
    }

    @Test
    fun `the ECP hand-check geometries satisfy the rule, stated as invariants`() {
        // ECPCombinedFootingHandCheckTest golden geometry: B 2300 with 3070 mm2 of bottom steel, L 5700 with 7530 mm2 of
        // transverse steel. The rule is asserted by its invariants, not by a hand number: the count covers the required area,
        // it covers the clear width at the maximum spacing, and it is never fewer than two bars.
        for ((width, area) in listOf(2300.0 to 3070.0, 5700.0 to 7530.0)) {
            val n = ECPCombinedFooting.barCountForSpacingBand(width, area, d14Area(), 100.0, 200.0)
            val clear = width - 2 * cover
            val areaCount = Math.ceil(area / d14Area()).toInt()
            val widthCount = Math.ceil(clear / 200.0).toInt() + 1
            assertTrue("width $width: $n bars must cover the required area ($areaCount)", n >= areaCount)
            assertTrue("width $width: $n bars must cover the clear width at 200 mm ($widthCount)", n >= widthCount)
            assertTrue("width $width: $n bars must be at least two", n >= 2)
            assertTrue("width $width: provided steel must cover the area", n * d14Area() >= area)
            assertTrue("width $width: spacing must stay at or under 200 mm", clear / (n - 1) <= 200.0 + 1e-9)
        }
    }
}
