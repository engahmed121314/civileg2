package com.civileg.app.domain.calculations

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The column minimum in ECP 203 6-2-5-2-b reads the storey height, and the storey height is an input on the page.
 * The result has to say which value it used, so a slab designed against a 3 m storey and one designed against a
 * 4.5 m storey cannot both read as the same note. numberOfFloors is gone from the input type: nothing read it.
 */
class FlatSlabStoreyHeightNoteTest {

    private fun design(storyHeight: Double) = ECPFlatSlab().design(
        FlatSlabInput(
            lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
            columnWidth = 400.0, columnDepth = 400.0,
            fcu = 30.0, fy = 400.0,
            clearCover = 25.0, storyHeight = storyHeight
        )
    )

    @Test
    fun theColumnMinimumNoteNamesTheStoreyHeightItUsed() {
        val three = design(3.0)
        assertTrue(
            "the note must print the entered storey height: ${three.codeNotes.filter { it.contains("6-2-5-2-b") }}",
            three.codeNotes.any { it.contains("6-2-5-2-b") && it.contains("3.00") }
        )
        val fourFive = design(4.5)
        assertTrue(
            "a 4.5 m storey must print 4.50 and not the 3.00 of the other design: ${fourFive.codeNotes.filter { it.contains("6-2-5-2-b") }}",
            fourFive.codeNotes.any { it.contains("6-2-5-2-b") && it.contains("4.50") }
        )
    }
}
