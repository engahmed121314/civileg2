package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test
import com.civileg.app.utils.SettingsManager
import io.mockk.mockk

/**
 * The drawing reads the head and column off the result the page holds, which is CalculatorEngine.SlabResult, not the
 * waffle engine's own result. So the slab result carries both numbers, stamped from the waffle design that ran.
 *
 * The zero case is a meaning, not an absence: a solid slab has no solid head at all, so 0.0 there is not applicable,
 * and a drawing must not read it as a head that was never designed. That is what the second case pins.
 */
class SlabResultHeadAndColumnTest {

    private val engine = CalculatorEngine(mockk<SettingsManager>(relaxed = true))

    private fun design(type: CalculatorEngine.SlabType) = engine.designSlab(
        lxM = 6.0, lyM = 7.5, deadLoad = 3.0, liveLoad = 3.0,
        fcu = 30.0, fy = 400.0, ts = 300.0, preferredDiameter = 12,
        code = DesignCode.ECP, type = type, ribWidth = 150.0, ribSpacing = 600.0, columnSize = 600.0
    )

    @Test
    fun aWaffleResultCarriesTheHeadAndColumnTheDesignRanWith() {
        val r = design(CalculatorEngine.SlabType.WAFFLE)
        assertEquals(
            "a waffle result must carry a solid head size: the head the design ran with is the column size, 600.0 mm, actual ${r.solidHeadSizeMm} mm",
            600.0, r.solidHeadSizeMm, 0.001
        )
        assertEquals(
            "a waffle result must carry the column width it ran with: expected 600.0 mm, actual ${r.columnWidthMm} mm",
            600.0, r.columnWidthMm, 0.001
        )
    }

    @Test
    fun aSolidSlabCarriesZeroAndThatMeansNotApplicable() {
        val r = design(CalculatorEngine.SlabType.SOLID)
        assertEquals(
            "a solid slab has no solid head, so the field is not applicable: expected 0.0 mm, actual ${r.solidHeadSizeMm} mm",
            0.0, r.solidHeadSizeMm, 0.0
        )
        assertEquals(
            "a solid slab has no waffle column width: expected 0.0 mm, actual ${r.columnWidthMm} mm",
            0.0, r.columnWidthMm, 0.0
        )
    }
}
