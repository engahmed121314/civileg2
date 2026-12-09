package com.civileg.app.domain.calculations

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The flexure depth of each group comes from the bar that group was given, not from a 12 mm stand-in. Before this,
 * one constant produced all the depths while the groups chose bars from 8 to 18 mm, so the Y column strip top on
 * phi14 was designed at the depth of a phi12 and the note printed two depths out of four.
 */
class FlatSlab318DepthTest {

    private fun engine() = FlatSlab318Core("SBC 304-CR-18", DesignCode.SBC, "ref", 25.0, 1.4, 1.7, "loads")

    @Test
    fun eachGroupIsDesignedAtItsOwnBar() {
        val notes = engine().design(FlatSlabInput()).codeNotes.joinToString(" | ")
        // Default panel, h = 250, cover 25: the Y column strip top carries phi14 under the phi12 X bar,
        // so d = 250 - 25 - 12 - 7 = 206 mm. The 12 mm stand-in printed 207 mm.
        assertTrue("the Y column strip top must be at the depth of its own bar: $notes", notes.contains("Col-Top-Y d = 206 mm (phi14)"))
        // The X column strip bottom carries phi8: d = 250 - 25 - 4 = 221 mm. The stand-in printed 219 mm.
        assertTrue("the X column strip bottom must be at the depth of its own bar: $notes", notes.contains("Col-Bot-X d = 221 mm (phi8)"))
        // Four groups in each direction, all four depths printed.
        listOf("Col-Top-X", "Col-Bot-X", "Mid-Top-X", "Mid-Bot-X", "Col-Top-Y", "Col-Bot-Y", "Mid-Top-Y", "Mid-Bot-Y")
            .forEach { assertTrue("the note must carry $it with its depth and bar: $notes", notes.contains("$it d = ")) }
    }
}
