package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

/**
 * A verdict that fails must print its cause.
 *
 * Two circular designs (D = 400 mm, fcu 25 at Pu = 2500 kN and fcu 35 at Pu = 3000 kN) came back
 * isSafe = false with an empty warning list: the axial ratio was over 1.0 and nothing appended a reason
 * for it. The verdict is now the absence of reasons, so the first test pins those two designs and the
 * second pins the rule over the whole sweep.
 */
class ECPColumnVerdictReasonTest {

    private val column = ECPColumn()

    private fun circular(d: Double, fcu: Double, pu: Double, mx: Double = 0.0, my: Double = 0.0) =
        column.calculateReinforcement(
            fcu = fcu, fy = 420.0, width = d, depth = d, axialLoad = pu,
            momentX = mx, momentY = my, loadCombination = LoadCombination.DEAD_LIVE, circular = true
        )

    @Test
    fun `the two silent circular designs fail on the steel limit of the concrete area and name it`() {
        // These two cases used to fail on the axial ratio, because the axial capacity clamped the steel it was given at
        // 4 per cent of width x depth. On a circle that area is 27 per cent larger than the concrete area, so the clamp
        // held 4 per cent of 160000 mm2 instead of 4 per cent of 125664, and the section read as an axial failure when
        // what it actually does is need more steel than 6-4-7 allows. The clamp is gone and the percentage is taken on
        // the concrete area, so the same cases fail on the limit that really binds.
        val cases = listOf(Triple(400.0, 25.0, 2500.0), Triple(400.0, 35.0, 3000.0))
        for ((d, fcu, pu) in cases) {
            val res = circular(d, fcu, pu)
            val label = "D=%.0f fcu=%.0f Pu=%.0f".format(d, fcu, pu)
            assertFalse("$label must still fail: the steel it needs is over the limit", res.isSafe)
            assertTrue("$label fails with an empty warning list", res.warnings.isNotEmpty())
            assertEquals("one English string per warning", res.warnings.size, res.warningsEn.orEmpty().size)
            assertTrue(
                "$label provides more steel than 4 per cent of the concrete area",
                res.astProvided > 0.04 * PI * d * d / 4.0
            )
            val limit = res.warnings.filter { it.contains("4.0% limit") }
            assertTrue("$label names the limit it crossed: ${res.warnings}", limit.isNotEmpty())
            assertTrue(
                "$label names the position's limit, not a flat 4 per cent: ${res.warnings}",
                res.warnings.any { it.contains("4.0% limit of an interior column") }
            )
        }
    }

    @Test
    fun `no design in the sweep returns unsafe with an empty warning list`() {
        val silent = mutableListOf<String>()
        var tested = 0
        var unsafe = 0
        fun check(d: Double, fcu: Double, pu: Double, mx: Double, my: Double) {
            val res = circular(d, fcu, pu, mx, my)
            tested++
            if (!res.isSafe) {
                unsafe++
                if (res.warnings.isEmpty()) silent += "D=%.0f fcu=%.0f Pu=%.0f Mx=%.0f My=%.0f util=%.4f".format(d, fcu, pu, mx, my, res.utilizationRatio)
            }
        }
        // The grid the defect was found in: pure axial, 216 designs.
        for (d in 300..800 step 100) for (fcu in listOf(25.0, 30.0, 35.0)) for (pu in 200..6000 step 500) {
            check(d.toDouble(), fcu, pu.toDouble(), 0.0, 0.0)
        }
        // A moment-carrying grid, so the diagram and the bar-arrangement checks fail too: 144 designs.
        for (d in 400..600 step 100) for (fcu in listOf(25.0, 35.0)) for (pu in 500..3000 step 500) for (mx in listOf(40.0, 90.0)) for (my in listOf(20.0, 40.0)) {
            check(d.toDouble(), fcu, pu.toDouble(), mx, my)
        }
        // One event, one message: a page that prints a refusal and then repeats it as a warning teaches the
        // engineer to stop reading both. The assertion is that no unsafe verdict exists without a reason the page
        // renders. On this branch that reason is a warning. When the circular refusal path lands on this file the
        // reason is the typed refusal field instead, so this must accept either and must not demand a duplicate
        // warning on top of a refusal the page already prints.
        assertEquals("the sweep size is pinned so a shrunken loop cannot pass this test", 360, tested)
        assertTrue("the sweep must contain failing designs, or this guard proves nothing", unsafe > 0)
        assertTrue("unsafe designs with an empty warning list: $silent", silent.isEmpty())
    }
}
