package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The punching check's own working reaches the page, in the notes list every other check writes to.
 *
 * The failure this pins: ACIAdvancedSlab.checkPunchingShear built five sentences - the ACI 22.6 heading, the
 * bo = 2(c1+d)+2(c2+d) line with its numbers, beta and alphaS, the three vc candidates with the governing one, and vu
 * against phi x vc - and added them to a local list that PunchingShearCheckResult had no field for and no caller read.
 * They were computed and dropped, so the one card on the page that an engineer would use to trust the punching number
 * carried none of its arithmetic.
 *
 * The notes now travel on the check result and are merged into the result's codeNotes, which is the list the results
 * page prints in its notes card - the same affordance, the same list, every other check's notes on that page.
 */
class ACIPunchingNotesReachThePageTest {

    private fun flatPlate() = ACIAdvancedSlab(com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER).designSlab(
        SlabType.FlatPlate(thickness = 200.0, panelLength = 6.0, panelWidth = 6.0, columnSize = 400.0),
        30.0, 420.0, 5.0, 3.0, null, LoadCombination.DEAD_LIVE
    )

    @Test
    fun thePunchingWorkingIsOnThePage() {
        val r = flatPlate()
        val check = r.punchingShearCheck
        assertTrue("the flat plate must carry a punching check for this test to measure anything", check != null)
        assertTrue(
            "the check itself must carry its working: ${check!!.codeNotes}",
            check.codeNotes.any { it.contains("ACI 22.6: Punching Shear") }
        )
        val notes = r.codeNotes.joinToString("\n")
        listOf(
            "ACI 22.6: Punching Shear",
            "bo = 2(c1+d)+2(c2+d)",
            "vc1=",
            "vu="
        ).forEach { needle ->
            assertTrue("the page's notes do not carry '$needle': $notes", notes.contains(needle))
        }
    }
}
