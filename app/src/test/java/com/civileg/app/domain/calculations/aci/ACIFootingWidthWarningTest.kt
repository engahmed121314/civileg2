package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plan width of an ACI combined footing is set by the bearing area, and the result says when that width is
 * narrower than the column plus the effective depth, because then the punching section at d/2 (ACI 318M-14 22.6.4.1)
 * falls outside the footing on both sides and the punching row the engine prints is not the section the footing has.
 *
 * The width is not widened to make that go away. Column plus effective depth is not a code value in ACI 318, ECP 203
 * or SBC 304, and a footing resized past its bearing check would be a different footing from the one the hand checks
 * describe.
 */
class ACIFootingWidthWarningTest {

    private fun design(axial1: Double, axial2: Double, columnWidth: Double, col2Width: Double, depth: Double = 600.0) =
        ACIFooting().designCombinedFooting(
            fcu = 30.0, fy = 420.0,
            axialLoad1 = axial1, axialLoad2 = axial2,
            distanceBetweenColumns = 3000.0,
            soilBearingCapacity = 400.0,
            footingDepth = depth,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnWidth = columnWidth, columnDepth = 400.0,
            col2Width = col2Width, col2Depth = 400.0
        , axial1 / 1.4, axial2 / 1.4)

    @Test
    fun `a width narrower than the column is refused, with the two numbers and the way out`() {
        // This case used to assert a WARNING: a 200 mm width under an 800 mm column, reported and not widened.
        // The behaviour it pinned is gone on purpose - a column that does not fit the plan at all is not a footing
        // with a thin punching section, it is a shape that cannot be built - so the assertion moves from a note to
        // the refusal, and the refusal carries what the note never did: what closes it.
        val thrown = runCatching { design(200.0, 200.0, 800.0, 800.0) }.exceptionOrNull()
        assertTrue("the plan is refused, not reported: ${thrown?.message}", thrown is IllegalArgumentException)
        val why = thrown!!.message.orEmpty()
        assertTrue("it names the width it has: $why", why.contains("200 mm"))
        assertTrue("and the column width it needs: $why", why.contains("800 mm"))
        assertTrue("and says what closes it: $why", why.contains("widen the plan"))
    }

    @Test
    fun `a width between the column and the column plus d is still assessed and carries its warning`() {
        // The band 0043 deliberately left alone. Two 1036 kN columns on 400 kPa ask for about 1000 mm of width for
        // an 800 mm column: the column fits, so nothing is refused, and the section at d/2 still runs off both side
        // edges, so the warning stays. If this test goes, the band between "the column does not fit" and "the
        // section does not fit" is untested and the next change to that boundary is invisible.
        val res = design(1036.0, 1036.0, 800.0, 800.0)
        assertTrue("the width is between the column and the column plus d: ${res.requiredWidth}",
            res.requiredWidth >= 800.0 && res.requiredWidth < 1315.0)
        val note = res.warnings.firstOrNull { it.contains("less than the column plus the effective depth") }
        assertTrue("no width warning in ${res.warnings}", note != null)
        assertTrue("it names column + d = 1315: $note", note!!.contains("1315"))
        assertTrue("and the d/2 that falls outside: $note", note.contains("d/2 = 258"))
    }

    @Test
    fun `a footing the bearing area sizes wider than its column carries no such warning`() {
        val res = design(1200.0, 1200.0, 400.0, 400.0)
        assertEquals(0, res.warnings.count { it.contains("less than the column plus the effective depth") })
    }
}
