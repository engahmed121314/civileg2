package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACITank
import com.civileg.app.domain.calculations.base.TankResult
import com.civileg.app.domain.calculations.base.TankSheetBarCount
import com.civileg.app.domain.calculations.base.TankSheetBarNotes
import com.civileg.app.domain.calculations.base.TankSheetBarLine
import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import com.civileg.app.domain.calculations.sbc.SBCTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank sheet's bar lines: a label as its own text, the callout beside it carrying count, diameter, spacing.
 *
 * tools/ci/check-sheet-glyphs.py reads every printed text that contains "@" and requires it to be exactly
 * "6Ø12 @ 160mm". The engines printed "Vertical: 6Ø12 @ 160mm" - a label glued in front of the bars - which is a
 * callout that does not parse, so the sheet failed the gate and the reader got no count to check against the
 * schedule. The pattern below is the one in that script and in SheetGlyphsTest, so a string that passes here passes
 * the checker for the same reason.
 *
 * The second half of each case is the merge: the callout beside a label must carry the numbers the result itself
 * holds, so the split cannot have changed, dropped or re-derived a value.
 */
class TankSheetBarLineTest {

    private val calloutPattern = Regex("^(\\d{1,3})[\u00D8\u03A6\u03C6\u2300](\\d{1,2})\\s*@\\s*(\\d{1,3})(\\s*mm)?$")
    private val barDiameters = setOf(6, 8, 10, 12, 14, 16, 18, 20, 22, 25, 28, 32, 36, 40)
    private val year = Regex("\\b(19|20)\\d{2}\\b")
    /** The page-citation shape tools/guards/no_page_citations.py refuses: the word printed followed by a page range. */
    private val pageCitation = Regex("(?i)printed\\s+(page\\s+)?\\d+[-\\u2013]\\d+")
    /** A code name carrying its edition ("ECP 203-2025", "ACI 318-14", "SBC 304-CR-18"): the sheet prints the name only. */
    private val editionDesignation = Regex("(?i)\\b(ECP|ACI|SBC)\\s*\\d{3}\\s*[-\\u2013]\\s*[0-9A-Z]")

    private val ecpRect = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
    private val ecpCirc = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.CIRCULAR_GROUND)
    private val aciRect = ACITank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
    private val aciCirc = ACITank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.CIRCULAR_GROUND)
    private val sbcRect = SBCTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
    private val sbcCirc = SBCTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.CIRCULAR_GROUND)

    private val all: List<Pair<String, TankResult>> = listOf(
        "ECP rectangular" to ecpRect, "ECP circular" to ecpCirc,
        "ACI rectangular" to aciRect, "ACI circular" to aciCirc,
        "SBC rectangular" to sbcRect, "SBC circular" to sbcCirc
    )

    /**
     * The entry that follows [label] in the bar lines, or null when the label is not there.
     *
     * Both results are searched, in order, because each one now carries only the bar lines its own design function
     * wrote: the wall's VERTICAL, HORIZONTAL and HOOP lines sit on the wall result, and BASE, EACH WAY on the base
     * result. Before the two lists were separated the engines passed one list to both functions, so every line appeared
     * on both results and searching the wall result alone happened to find the base's line too.
     */
    private fun calloutAfter(result: TankResult, label: String): String? {
        listOf(result.wallReinforcement.barNotes, result.baseReinforcement.barNotes).forEach { notes ->
            val i = notes.indexOf(label)
            if (i >= 0 && i + 1 < notes.size) return notes[i + 1]
        }
        return null
    }

    @Test
    fun everyBarTextOnTheTankSheetParsesAsACallout() {
        all.forEach { (name, result) ->
            val notes = result.wallReinforcement.barNotes + result.baseReinforcement.barNotes
            val withAt = notes.filter { it.contains("@") }
            assertTrue("$name prints no bar callout at all, so this test proves nothing", withAt.isNotEmpty())
            withAt.forEach { text ->
                val m = calloutPattern.matchEntire(text.trim())
                assertTrue("$name: a callout that does not parse as count, diameter, spacing: \"$text\"", m != null)
                val count = m!!.groupValues[1].toInt()
                val dia = m.groupValues[2].toInt()
                val spacing = m.groupValues[3].toInt()
                assertTrue("$name: count $count outside 1..200 in \"$text\"", count in 1..200)
                assertTrue("$name: diameter $dia is not a bar the app offers, in \"$text\"", dia in barDiameters)
                assertTrue("$name: spacing $spacing outside 25..600 in \"$text\"", spacing in 25..600)
            }
        }
    }

    @Test
    fun theLabelIsItsOwnTextAndCarriesNoBars() {
        all.forEach { (name, result) ->
            val labels = result.wallReinforcement.barNotes.filter { note ->
                listOf("VERTICAL", "HORIZONTAL", "HOOP", "BASE").any { note.startsWith(it) }
            }
            assertTrue("$name prints no bar label", labels.isNotEmpty())
            labels.forEach { label ->
                assertFalse("$name: the label still carries the bars: \"$label\"", label.contains("@"))
                assertFalse("$name: the label still carries a diameter sign: \"$label\"",
                    label.any { it in "\u00D8\u03A6\u03C6\u2300" })
            }
        }
    }

    @Test
    fun theRectangularWallAndBaseCalloutsCarryTheResultsOwnNumbers() {
        listOf("ECP" to ecpRect, "ACI" to aciRect, "SBC" to sbcRect).forEach { (name, r) ->
            val wall = r.wallReinforcement
            assertEquals("$name wall vertical", TankSheetBarLine.callout(wall.numberOfBars, wall.barDiameter.toInt(), wall.spacing.toInt()), calloutAfter(r, "VERTICAL"))
            val base = r.baseReinforcement
            assertEquals("$name base", TankSheetBarLine.callout(base.numberOfBars, base.barDiameter.toInt(), base.spacing.toInt()), calloutAfter(r, "BASE, EACH WAY"))
        }
    }

    @Test
    fun theCircularHoopAndVerticalCalloutsCarryTheResultsOwnNumbers() {
        listOf("ECP" to ecpCirc, "ACI" to aciCirc, "SBC" to sbcCirc).forEach { (name, r) ->
            val wall = r.wallReinforcement
            val hoopLabel = wall.barNotes.first { it.startsWith("HOOP") }
            assertEquals("$name hoop", TankSheetBarLine.callout(wall.numberOfBars, wall.barDiameter.toInt(), wall.spacing.toInt()), calloutAfter(r, hoopLabel))
            assertEquals("$name vertical", TankSheetBarLine.callout((1000.0 / wall.tiesSpacing).let { Math.ceil(it).toInt() }, wall.tiesDiameter.toInt(), wall.tiesSpacing.toInt()), calloutAfter(r, "VERTICAL"))
        }
    }

    @Test
    fun noTankSheetStringCarriesAnEditionYearOrAPageCitation() {
        all.forEach { (name, result) ->
            val printed = result.wallReinforcement.codeNotes + result.baseReinforcement.codeNotes +
                result.wallReinforcement.barNotes + result.baseReinforcement.barNotes + result.codeRefs
            assertTrue("$name prints no sheet strings", printed.isNotEmpty())
            printed.forEach { text ->
                assertFalse("$name: an edition year on the sheet: \"$text\"", year.containsMatchIn(text))
                assertFalse("$name: a page citation on the sheet: \"$text\"", pageCitation.containsMatchIn(text))
                assertFalse("$name: a code name carrying its edition on the sheet: \"$text\"", editionDesignation.containsMatchIn(text))
            }
        }
    }

    @Test
    fun aRefusedRowPrintsNoCountAndNoCallout() {
        // placeable = false is the engine refusing the row: no layout exists, so the fallback must not manufacture one.
        assertEquals(0, TankSheetBarCount.perMetre(0, 160.0, placeable = false))
        assertEquals(0, TankSheetBarCount.perMetre(7, 160.0, placeable = false))
        val lines = TankSheetBarNotes.lines(0, 12.0, 160.0, null, null, 35.0, wallPlaceable = false)
        assertEquals("WALL MAIN: NO BARS PLACED (THE ENGINE RETURNED NO WALL BAR)", lines[0])
        assertTrue("a refused row prints no callout at all: $lines", lines.none { it.contains("@") })
        assertEquals("COVER 35 mm.", lines[1])
    }

    @Test
    fun aCountDerivedFromSpacingIsCeiledAndNotRounded() {
        // Bars at 160 c/c across a metre sit at 0, 160 ... 960: seven of them. round(1000/160) said six, and a schedule
        // that says six where the design places seven under-reports the take-off.
        assertEquals(7, TankSheetBarCount.perMetre(0, 160.0))
        assertEquals(9, TankSheetBarCount.perMetre(0, 120.0))
        assertEquals(5, TankSheetBarCount.perMetre(0, 200.0))
        assertEquals(0, TankSheetBarCount.perMetre(0, 0.0))
    }

    @Test
    fun theDesignsOwnCountIsPrintedRatherThanASecondDerivationOfIt() {
        assertEquals(6, TankSheetBarCount.perMetre(6, 160.0))
        assertEquals("6\u00D812 @ 160mm", TankSheetBarNotes.lines(6, 12.0, 160.0, null, null, 35.0)[1])
        // The horizontal pair has no count on the result, so the sheet derives it with the engines' rule.
        assertEquals("9\u00D810 @ 120mm", TankSheetBarNotes.lines(6, 12.0, 160.0, 10.0, 120.0, 35.0)[4])
    }

    @Test
    fun theShapeIsTheOneTheCheckerAccepts() {
        // The exact string the gate sees, built the way the engines build it.
        val line = TankSheetBarLine.callout(6, 12, 160)
        assertEquals("6\u00D812 @ 160mm", line)
        assertEquals(listOf("VERTICAL", "6\u00D812 @ 160mm"), TankSheetBarLine.notes("VERTICAL", 6, 12, 160))
        assertTrue("the callout must parse: $line", calloutPattern.matchEntire(line) != null)
    }

    @Test
    fun theDxfNotesBlockPrintsEachLabelAndItsCalloutAsTwoEntries() {
        val lines = TankSheetBarNotes.lines(6, 12.0, 160.0, 10.0, 120.0, 35.0)
        assertEquals(
            listOf("WALL MAIN", "6\u00D812 @ 160mm", "COVER 35 mm.", "WALL HORIZONTAL, EACH FACE (SHOWN AS DOTS)", "9\u00D810 @ 120mm"),
            lines
        )
        lines.filter { it.contains("@") }.forEach { text ->
            assertTrue("the notes block prints a callout that does not parse: \"$text\"", calloutPattern.matchEntire(text) != null)
        }
        lines.filterNot { it.contains("@") }.forEach { text ->
            assertFalse("a note without bars still carries a diameter sign: \"$text\"", text.any { it in "\u00D8\u03A6\u03C6\u2300" })
        }
    }

    @Test
    fun theDxfNotesBlockDropsTheHorizontalLineWhenThereAreNoHorizontalBars() {
        assertEquals(
            listOf("WALL MAIN", "6\u00D812 @ 160mm", "COVER 35 mm."),
            TankSheetBarNotes.lines(6, 12.0, 160.0, null, null, 35.0)
        )
    }

    @Test
    fun theDxfNotesBlockCarriesTheNumbersItWasGiven() {
        // The merge: what the two entries print is the count, diameter and spacing handed in, not a re-derived set.
        val lines = TankSheetBarNotes.lines(6, 12.0, 160.0, 10.0, 120.0, 35.0)
        val main = calloutPattern.matchEntire(lines[1])!!
        assertEquals(6, main.groupValues[1].toInt())
        assertEquals(12, main.groupValues[2].toInt())
        assertEquals(160, main.groupValues[3].toInt())
        val horizontal = calloutPattern.matchEntire(lines[4])!!
        assertEquals(10, horizontal.groupValues[2].toInt())
        assertEquals(120, horizontal.groupValues[3].toInt())
    }
}
