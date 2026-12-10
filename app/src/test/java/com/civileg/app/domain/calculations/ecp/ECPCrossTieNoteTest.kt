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
 *
 * The 1 % branch is tested in ShearWallHoopTriggerReachedTest, not here: it became reachable when the vertical steel
 * started being sized from the moment rather than laid out at the minimum ratio, and a wall given a large moment now
 * lands on 2 % and above. The two tests below therefore give their walls the small moments that leave the ratio
 * under 1 %, because their subject is the compression condition and the condition that could not run, not the ratio
 * test. Without that the ratio test decides first and prints its own line, which is what CI caught on 10 Dec.
 */
class ECPCrossTieNoteTest {

    private val engine = ECPShearWall()

    private fun notes(input: ShearWallInput) = engine.designWall(input).codeNotes

    private fun rows(input: ShearWallInput) = engine.designWall(input).safetyChecks

    private fun noteStartingWith(notes: List<String>, prefix: String) =
        notes.firstOrNull { it.startsWith(prefix) }

    @Test
    fun `an ordinary wall wholly in compression prints c against Lw and the 6 mm hoop of its clause`() {
        // 5000 kN and 200 kN.m on 2000 x 200 puts the neutral axis at 2127 mm, past the 2000 mm wall: the compression
        // condition is met while the steel ratio is 0.45 %, well under the 1 % test. The moment is entered small on
        // purpose: at the 3000 kN.m default the vertical search sizes 50 T20, the ratio is 3.93 %, and the 1 % branch
        // prints instead. The wall this test is about is the one whose section is wholly in compression.
        val notes = notes(ShearWallInput(wallType = WallType.ORDINARY, numberOfStories = 5, wallLength = 2000.0, wallThickness = 200.0,
            bendingMoment = 200.0))
        val tie = noteStartingWith(notes, "Cross ties (6-5-2-2-2):")
        assertTrue("the trigger is not reported: $notes", tie != null)
        assertTrue("the proof is not a depth against a depth: $tie",
            tie!!.contains("c = 2127 mm against Lw = 2000 mm, so the whole section is in compression"))
        assertFalse("a percentage test is quoted for a condition it did not decide: $tie",
            tie.contains("1.00 %"))
        val sizing = noteStartingWith(notes, "Closed hoops not less than")
        assertTrue("the hoop size is not printed: $notes", sizing != null)
        assertTrue("an ordinary wall is held to 6 mm, not the ductile 8 mm: $sizing",
            sizing!!.contains("not less than 6 mm or 0.25 x"))
        assertTrue("the point density is missing: $sizing", sizing.contains("four points per square metre"))
    }

    @Test
    fun `a wall whose flexure did not run says the condition could not be determined`() {
        // 20000 kN and 200 kN.m on 2000 x 300 is above what the block model carries even with the largest layout the
        // vertical search will produce for the section, so flexure returns no depth and the compression condition
        // cannot be answered either way. It was 12000 kN until 10 Dec, which the search now reaches by sizing 46 T20:
        // the block model carries 12000 kN once that steel is in it, so the case had stopped being the case. The
        // section is a wall (2000 > 5 x 300).
        val input = ShearWallInput(wallType = WallType.ORDINARY, numberOfStories = 5, wallLength = 2000.0, wallThickness = 300.0,
            axialLoad = 20000.0, bendingMoment = 200.0)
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
        val input = ShearWallInput(wallType = WallType.ORDINARY, numberOfStories = 5)
        val notes = notes(input)
        assertTrue("a note is printed for a wall that needs no hoops: $notes",
            notes.none { it.startsWith("Cross ties") || it.startsWith("Closed hoops") })
        val row = rows(input).firstOrNull { it.name.startsWith("Cross ties not required (6-5-2-2-2)") }
        assertTrue("the verdict row is missing: ${rows(input)}", row != null)
        assertEquals(0.41, row!!.value, 0.01)
        assertEquals(1.0, row.limit, 0.0)
    }
}
