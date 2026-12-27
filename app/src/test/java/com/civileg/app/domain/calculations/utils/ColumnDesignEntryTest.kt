// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The live column entry point's input guard, and the one behaviour of it that has no other pin.
 *
 * Both were held only by ColumnDesignEngineTest, which pinned a dead engine (nothing in main reached
 * ColumnDesignEngine; the column page runs CalculatorEngine.designColumn -> ECPColumn/ACIColumn/SBCColumn).
 * That file is deleted with the engine, and these are the two things it held that the live path did not:
 * the InputGuard block at the top of designColumn had no exception test at all, and no test asserted that
 * the required steel rises with the load.
 *
 * Carried over with a decision attached: the deleted engine's fifth case was a zero bar diameter, which the live
 * entry point did not guard. It does now. The page requires a positive integer diameter in both modes
 * (FormValidator POSITIVE_INT, default 16) and passes it on the automatic call as well, so a zero there is a caller
 * that invented one rather than an automatic design, and refusing it does not touch the automatic path. The positive
 * control below pins that side: an automatic design with a real diameter still designs.
 */
class ColumnDesignEntryTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(
        width: Double = 300.0, depth: Double = 300.0, pu: Double = 1000.0,
        mx: Double = 0.0, my: Double = 0.0,
        fcu: Double = 30.0, fy: Double = 400.0, clearHeight: Double = 3000.0,
        horizontalKn: Double = 0.0, preferredDiameter: Int = 16, code: DesignCode = DesignCode.ECP
    ) = engine.designColumn(
        width = width, depth = depth, pu = pu, mx = mx, my = my,
        fcu = fcu, fy = fy, code = code, clearHeight = clearHeight,
        horizontalKn = horizontalKn, preferredDiameter = preferredDiameter
    )

    // ── The nine inputs the guard refuses, one test each ──

    @Test(expected = IllegalArgumentException::class)
    fun `zero width is refused`() {
        design(width = 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero depth is refused`() {
        design(depth = 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative fcu is refused`() {
        design(fcu = -30.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero fy is refused`() {
        design(fy = 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero clear height is refused`() {
        design(clearHeight = 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative axial load is refused`() {
        design(pu = -1.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative moment about x is refused`() {
        design(mx = -1.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative moment about y is refused`() {
        design(my = -1.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative horizontal force is refused`() {
        design(horizontalKn = -1.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero bar diameter is refused`() {
        design(preferredDiameter = 0)
    }

    /**
     * The other side of that guard: an automatic design carries a real diameter, and the guard must not refuse it.
     * The page requires a positive integer diameter in both modes (FormValidator POSITIVE_INT, default 16) and passes
     * it on the automatic call too, so this is what the page sends when the engineer expresses no preference.
     */
    @Test
    fun `an automatic design with a real diameter still designs`() {
        val r = design(preferredDiameter = 16)
        assertTrue("required steel is positive", r.astRequiredMm2 > 0.0)
    }

    // ── The behaviour the deleted engine's last numeric test held ──

    @Test
    fun `required steel does not fall as the axial load rises`() {
        val low = design(pu = 800.0, code = DesignCode.ACI)
        val high = design(pu = 2500.0, code = DesignCode.ACI)
        assertTrue(
            "required steel fell from ${low.astRequiredMm2} mm2 at 800 kN to ${high.astRequiredMm2} mm2 at 2500 kN",
            high.astRequiredMm2 >= low.astRequiredMm2
        )
        assertTrue("required steel is positive at 800 kN", low.astRequiredMm2 > 0.0)
    }
}
