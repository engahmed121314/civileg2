package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A section that needs compression steel is refused by name, on all three codes, and carries no steel figure.
 *
 * What stood here before: the ACI and SBC flexure paths returned rhoMaxTc x b x d as the required area - the most a
 * singly reinforced section of that size may hold - with a warning beside it. A ceiling printed where a design goes is
 * read as a design, and it was printed for a section the code says cannot be reinforced in tension alone. The doubly
 * reinforced engine exists in each of the three classes and no path in the app calls it; its d' would be a default
 * rather than a choice the engineer made, so the row says what is missing instead of issuing a number.
 *
 * The case: 250 x 350 mm, d 300, fcu 25, fy 420, M 400 kN.m.
 *   ACI/SBC: fc = 0.8 x 25 = 20 MPa, m = 420 / (0.85 x 20) = 24.71,
 *            Rn = 400e6 / (0.9 x 250 x 300^2) = 19.75 MPa,
 *            1 - 2 m Rn / fy = 1 - 2 x 24.71 x 19.75 / 420 = -1.32 < 0, so no singly reinforced area carries it.
 *   ECP:     K = 400e6 / (25 x 250 x 300^2) = 0.711, over the singly reinforced limit at this fcu and fy.
 * The control is the same section at a moment it can carry.
 */
class CompressionSteelRefusalTest {

    private val width = 250.0
    private val d = 300.0
    private val h = 350.0
    private val fcu = 25.0
    private val fy = 420.0

    private fun aci(moment: Double) = ACIBeam().calculateFlexureReinforcement(
        fcu = fcu, fy = fy, width = width, effectiveDepth = d, totalDepth = h,
        designMoment = moment, loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun sbc(moment: Double) = SBCBeam().calculateFlexureReinforcement(
        fcu = fcu, fy = fy, width = width, effectiveDepth = d, totalDepth = h,
        designMoment = moment, loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun ecp(moment: Double) = ECPBeam().calculateFlexureReinforcement(
        fcu = fcu, fy = fy, width = width, effectiveDepth = d, totalDepth = h,
        designMoment = moment, loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun `a section that needs compression steel is refused by name on every code`() {
        for ((code, r) in listOf("ACI" to aci(400.0), "SBC" to sbc(400.0), "ECP" to ecp(400.0))) {
            assertTrue("$code: the row must report that it needs compression steel", r.compressionSteelRequired)
            assertFalse("$code: and must not be placeable, so no bar count is printed", r.placeable)
            val reason = r.placementProblem
            assertNotNull("$code: a refusal with no sentence is the silence it replaced", reason)
            assertTrue(
                "$code: the sentence must name what is missing: $reason",
                reason!!.contains("compression steel")
            )
            assertTrue(
                "$code: the sentence must say what to change: $reason",
                reason.contains("Increase the depth") || reason.contains("increase the depth")
            )
            assertTrue(
                "$code: the sentence must carry a number, the demand or the limit: $reason",
                Regex("\\d").containsMatchIn(reason)
            )
        }
    }

    @Test
    fun `the clause each code is refused against is named`() {
        assertTrue("ACI names its limit", aci(400.0).placementProblem!!.contains("21.2.2"))
        assertTrue("SBC names its limit", sbc(400.0).placementProblem!!.contains("21.2.2"))
        assertTrue("ECP names its limit", ecp(400.0).placementProblem!!.contains("4-2-1-2"))
    }

    @Test
    fun `the control section is designed and not refused`() {
        // The same section at 60 kN.m: singly reinforced, placeable, and the flag is not set, so the card prints the
        // steel. Without this the test above would pass on an engine that refused everything.
        for ((code, r) in listOf("ACI" to aci(60.0), "SBC" to sbc(60.0), "ECP" to ecp(60.0))) {
            assertFalse("$code: an ordinary section must not be refused", r.compressionSteelRequired)
            assertTrue("$code: and its bars must be placeable", r.placeable)
            assertTrue("$code: with an area to print", r.astRequired > 0.0)
        }
    }
}
