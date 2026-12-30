package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Test

/**
 * A verdict that fails must print its cause.
 *
 * Two circular designs (D = 400 mm, fcu 25 at Pu = 2500 kN and fcu 35 at Pu = 3000 kN) came back
 * isSafe = false with an empty warning list: the axial ratio was over 1.0 and nothing appended a reason
 * for it. The verdict is now the absence of reasons, so the first test pins those two designs and the
 * second pins the rule over the whole sweep.
 */
class ECPColumnVerdictReasonTest {

    private val column = ECPColumn(40.0)

    private fun circular(d: Double, fcu: Double, pu: Double, mx: Double = 0.0, my: Double = 0.0) =
        column.calculateReinforcement(
            fcu = fcu, fy = 420.0, width = d, depth = d, axialLoad = pu,
            momentX = mx, momentY = my, loadCombination = LoadCombination.DEAD_LIVE, circular = true
        )

    @Test
    fun `the two silent circular designs fail on the axial ratio and name it`() {
        val cases = listOf(Triple(400.0, 25.0, 2500.0), Triple(400.0, 35.0, 3000.0))
        for ((d, fcu, pu) in cases) {
            val res = circular(d, fcu, pu)
            val label = "D=%.0f fcu=%.0f Pu=%.0f".format(d, fcu, pu)
            assertFalse("$label must still fail: the axial demand is over the axial capacity", res.isSafe)
            assertTrue("$label fails with an empty warning list", res.warnings.isNotEmpty())
            assertEquals("one English string per warning", res.warnings.size, res.warningsEn.orEmpty().size)
            // The check that produced the fail is the axial ratio, not the steel or the bar arrangement.
            assertTrue("$label reports a utilisation above 1.0", res.utilizationRatio > 1.0)
            // 6-4-7's ceiling is of the concrete section, and a circle's concrete section is pi d squared / 4: on
            // D = 400 the clause's 4 per cent is 5 026.5 mm2 where the square's was 6 400. Both designs in this test
            // need more than 5 026.5 - 5 136 mm2 and 5 427 mm2 from Eq 4-12-a on the circle - so both are over the
            // clause's ceiling, and the engine says so twice: the note prints the required area it could not place
            // inside the maximum, and a warning names the provided steel against the limit. The assertion used to read
            // "astProvided < 5 026.5", which was true only on the square basis this re-cut corrects: it pinned a
            // property these designs never had. What it pins now is the property that matters - the steel is over the
            // ceiling and the verdict carries that fact rather than hiding it.
            val ceiling = 0.04 * kotlin.math.PI * d * d / 4.0
            assertTrue("$label is over the 4% limit of the concrete section: ${res.astProvided} against $ceiling",
                res.astProvided > ceiling)
            assertTrue("$label names the ceiling it exceeds: ${res.warnings}",
                res.warnings.any { it.contains("exceeds the") && it.contains("limit") })
            val axial = res.warnings.filter { it.contains("Axial demand") }
            assertEquals("$label must name the axial check once, not just warn: ${res.warnings}", 1, axial.size)
            assertTrue("the reason carries the demand: ${axial.single()}", axial.single().contains("Pu=%.0f".format(pu)))
            // The form, not the content: the reason prints the ratio at three decimals, and what the assertion owes is
            // that the number in the sentence is the number the verdict used, not a spelling of "1.0".
            val printed = Regex("utilisation ([0-9.]+)").find(axial.single())?.groupValues?.get(1)?.toDoubleOrNull()
            assertNotNull("the reason carries a utilisation: ${axial.single()}", printed)
            assertEquals("the reason carries the verdict's own ratio: ${axial.single()}",
                res.utilizationRatio, printed!!, 5e-4)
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
