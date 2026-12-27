// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import com.civileg.app.domain.calculations.sbc.SBCRetainingWall
import com.civileg.app.domain.entities.CodeReference
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304 11.7.2.3 and ACI 318 11.7.2.3 both require distributed reinforcement in two layers in a wall over 250 mm, and
 * both exempt basement walls and cantilever retaining walls. The engines design one layer per direction and said nothing
 * about which case the element is in, so a reader could not tell whether the two-layer rule was met or quietly missed.
 * The note now names the case and what this page does with the bars.
 */
class RetainingWallTwoLayerNoteTest {

    private fun input() = RetainingWallInput(
        wallHeight = 4.0, stemBaseThickness = 0.4, stemTopThickness = 0.25,
        baseWidth = 2.0, baseThickness = 0.4, toeLength = 0.6, heelLength = 1.0,
        soilDensity = 18.0, frictionAngle = 30.0, surchargeLoad = 10.0,
        waterTableDepth = 5.0, fcu = 25.0, fy = 400.0
    )

    @Test
    fun theSbcWallSaysWhichCaseItIsAndWhatItDesigns() {
        val note = CodeReference.SBC.RW_TWO_LAYER
        assertTrue("the clause: $note", note.contains("11.7.2.3"))
        assertTrue("the exception: $note", note.contains("except basement walls and cantilever retaining walls"))
        assertTrue("what this page designs: $note", note.contains("one layer per direction"))
        assertTrue("and what the schedule counts: $note", note.contains("at both faces"))
        assertFalse("no printed edition year may reach a reader: $note", Regex("""(19|20)\d\d""").containsMatchIn(note))
        assertTrue(
            "the note must reach the page",
            SBCRetainingWall().designRetainingWall(input()).codeNotes.any { it == note }
        )
    }

    @Test
    fun theAciWallSaysTheSameInItsOwnCodeName() {
        val note = CodeReference.ACI.RW_TWO_LAYER
        assertTrue("the clause: $note", note.contains("11.7.2.3"))
        assertTrue("the exception: $note", note.contains("except basement walls and cantilever retaining walls"))
        assertTrue("what this page designs: $note", note.contains("one layer per direction"))
        assertFalse("no printed edition year may reach a reader: $note", Regex("""(19|20)\d\d""").containsMatchIn(note))
        assertTrue(
            "the note must reach the page",
            ACIRetainingWall().designRetainingWall(input()).codeNotes.any { it == note }
        )
    }

    @Test
    fun theEcpWallDoesNotClaimAClauseItDoesNotHave() {
        // The ECP engine has no 11.7.2.3 and must not borrow the ACI/SBC sentence: its own note list is where its
        // steel rules live, and a note from another code on an ECP page would be the same defect in reverse.
        val notes = ECPRetainingWall().designRetainingWall(input()).codeNotes
        assertTrue("the ECP page must not carry the SBC/ACI two-layer note", notes.none { it.contains("11.7.2.3") })
    }
}
