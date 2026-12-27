// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.entities.CodeReference
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shear wall engine cited "ECP 203: Section 8-3 (Shear Walls)". Chapter 8 of ECP 203 is quality control of
 * reinforced concrete works, and its 8-3 is quality control: the section number was transposed. The shear resistance of
 * a shear wall is 6-8-3, and its 6-8-3-1 sets the stress limit qu <= qumax by Eq 6-65 - the equation this engine
 * actually evaluates in ECP2025WallShear. The note now says so, and it reaches the page through codeNotes.
 */
class ECPShearWallCodeCiteTest {

    private fun result() = ECPShearWall().designWall(
        ShearWallInput(
            WallType.ORDINARY, 4000.0, 300.0, 3000.0, 10, 5000.0, 800.0, 3000.0,
            30.0, 400.0, 250.0, 25.0
        )
    )

    @Test
    fun theShearWallNoteCitesTheSectionThatGovernsShearWalls() {
        val note = CodeReference.ECP.SW_SHEAR
        assertTrue("the note must name 6-8-3: $note", note.contains("6-8-3"))
        assertTrue("the note must name the equation the engine evaluates: $note", note.contains("6-65"))
        assertFalse("chapter 8 is quality control, not walls: $note", note.contains("Section 8-3"))
        assertFalse("and the note is no longer an unverified placeholder: $note", note.contains("clause not verified"))
    }

    @Test
    fun theNoteReachesThePage() {
        val notes = result().codeNotes
        assertTrue("the engine must print the cite it is judged by: $notes", notes.any { it == CodeReference.ECP.SW_SHEAR })
        assertTrue("and no note may name the transposed section: $notes", notes.none { it.contains("Section 8-3") })
    }
}
