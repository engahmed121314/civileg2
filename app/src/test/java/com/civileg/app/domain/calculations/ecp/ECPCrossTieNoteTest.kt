package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cross-tie line has to state this wall, not the rule.
 *
 * Two clauses carry two different rules and two different hoop sizes: 6-8-3-3-2 (ج) for a ductile wall
 * (vertical steel above 1 % of the section, hoops 8 mm or 0.25 x the vertical bar), 6-5-2-2-2 for an ordinary
 * one (the same 1 % test OR all stresses compressive, hoops 6 mm or 0.25 x the vertical bar). The tests below
 * pin that the page prints which condition this wall met, with its own two numbers, and prints the hoop size
 * of the clause it cited. A wall whose compression condition did not run says so and gets no verdict row.
 */
class ECPCrossTieNoteTest {

    private val engine = ECPShearWall()

    private fun notes(input: ShearWallInput) = engine.designWall(input).codeNotes

    private fun rows(input: ShearWallInput) = engine.designWall(input).safetyChecks

    private fun noteStartingWith(notes: List<String>, prefix: String) =
        notes.firstOrNull { it.startsWith(prefix) }

    @Test
    fun `a ductile wall over one per cent prints the percentage and the ductile hoop size`() {
        // Lw 125 x bw 120: the minimum-ratio layout still places one bar per curtain, so the provided ratio is
        // 1.05 % of the section. Ugly geometry, and the only way this engine reaches the trigger.
        val notes = notes(ShearWallInput(numberOfStories = 5, wallType = WallType.SPECIAL, wallLength = 125.0,
            wallThickness = 120.0, shearDepth = 100.0))
        val tie = noteStartingWith(notes, "Cross ties (6-8-3-3-2 (ج)):")
        assertTrue("the trigger is not reported: $notes", tie != null)
        assertTrue("the comparison is not this wall's: $tie",
            tie!!.contains("the distributed vertical steel is 1.05 % of the section, above the 1.00 %"))
        val sizing = noteStartingWith(notes, "Closed hoops not less than")
        assertTrue("the hoop size is not printed: $notes", sizing != null)
        assertTrue("a ductile wall is held to 8 mm: $sizing", sizing!!.contains("not less than 8 mm or 0.25 x"))
        assertTrue("the point density is missing: $sizing", sizing.contains("four points per square metre"))
    }

    @Test
    fun `an ordinary wall over one per cent is held to the 6 mm hoop of its own clause`() {
        val notes = notes(ShearWallInput(numberOfStories = 5, wallLength = 100.0, wallThickness = 160.0))
        val tie = noteStartingWith(notes, "Cross ties (6-5-2-2-2):")
        assertTrue("the trigger is not reported: $notes", tie != null)
        assertTrue("the comparison is not this wall's: $tie",
            tie!!.contains("the distributed vertical steel is 1.41 % of the section, above the 1.00 %"))
        val sizing = noteStartingWith(notes, "Closed hoops not less than")
        assertTrue("the hoop size is not printed: $notes", sizing != null)
        assertTrue("an ordinary wall is held to 6 mm, not the ductile 8 mm: $sizing",
            sizing!!.contains("not less than 6 mm or 0.25 x"))
    }

    @Test
    fun `an ordinary wall wholly in compression prints c against Lw and not a percentage test`() {
        // 5000 kN on 2000 x 200 puts the neutral axis at 2127 mm, past the 2000 mm wall: the compression
        // condition is met while the steel ratio is 0.45 %, well under the 1 % test.
        val notes = notes(ShearWallInput(numberOfStories = 5, wallLength = 2000.0, wallThickness = 200.0))
        val tie = noteStartingWith(notes, "Cross ties (6-5-2-2-2):")
        assertTrue("the trigger is not reported: $notes", tie != null)
        assertTrue("the proof is not a depth against a depth: $tie",
            tie!!.contains("c = 2127 mm against Lw = 2000 mm, so the whole section is in compression"))
        assertFalse("a percentage test is quoted for a condition it did not decide: $tie",
            tie.contains("1.00 %"))
    }

    @Test
    fun `a wall whose flexure did not run says the condition could not be determined`() {
        // 5000 kN on 600 x 200 is above what the block model carries, so flexure returns no depth and the
        // compression condition cannot be answered either way.
        val input = ShearWallInput(numberOfStories = 5, wallLength = 600.0, wallThickness = 200.0)
        val notes = notes(input)
        val tie = noteStartingWith(notes, "Cross ties (6-5-2-2-2):")
        assertTrue("the condition is not reported: $notes", tie != null)
        assertTrue("the line does not say the condition could not be determined: $tie",
            tie!!.contains("could not be determined, because flexure did not run"))
        assertFalse("the line states an answer it does not have: $tie",
            tie.contains("so the whole section is in compression"))
        val rows = rows(input)
        assertFalse("a verdict row is printed for a condition that did not run: $rows",
            rows.any { it.name.startsWith("Cross ties not required") })
    }

    @Test
    fun `a wall that meets neither condition gets the verdict row and no note`() {
        val input = ShearWallInput(numberOfStories = 5)
        val notes = notes(input)
        assertTrue("a note is printed for a wall that needs no hoops: $notes",
            notes.none { it.startsWith("Cross ties") || it.startsWith("Closed hoops") })
        val row = rows(input).firstOrNull { it.name.startsWith("Cross ties not required (6-5-2-2-2)") }
        assertTrue("the verdict row is missing: ${rows(input)}", row != null)
        assertEquals(0.41, row!!.value, 0.01)
        assertEquals(1.0, row.limit, 0.0)
    }
}
