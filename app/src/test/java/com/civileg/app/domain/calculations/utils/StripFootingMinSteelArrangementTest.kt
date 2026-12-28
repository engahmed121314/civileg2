package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.ecp.ECP2025FootingRules
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 6-7-1 item 2 gives a strip footing two floors: five 12 mm bars per metre, or the eight 10 mm bars per metre it
 * permits as an arrangement. The alternative is the heavier floor - 628.3 against 565.5 mm2 per metre - so choosing it can
 * only raise the steel the section needs, and it is never the engine's way to make a number pass. The design states the
 * floor it used, and the note carries the same words to the report and the sheet.
 */
class StripFootingMinSteelArrangementTest {
    private fun input(arrangement: StripFootingEngine.MinSteelArrangement) = StripFootingEngine.Input(
        lengthMm = 6000.0, widthMm = 1200.0, thicknessMm = 300.0,
        columns = listOf(
            StripFootingEngine.Column(1500.0, 400.0, 400.0, 800.0, 500.0),
            StripFootingEngine.Column(4500.0, 400.0, 400.0, 800.0, 500.0)
        ),
        wall = null, soilAllowableKpa = 150.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP,
        // The cover is stated here because the engine refuses to default one: ECP prints no cast-against-ground cover,
        // so a constant inside the engine would be a number the code does not give and every effective depth is
        // measured from it. 75 mm is the cover the footing tests in this repo state, and an entered cover is printed
        // as the user's own input.
        coverMm = 75.0,
        minSteelArrangement = arrangement
    )

    @Test
    fun theTwoFloorsAreTheClausesOwnAndTheAlternativeIsTheHeavierOne() {
        // The floors are the clause's own numbers and a cover cannot move them. The required area can: it is
        // max(flexure, floor), and flexure is a function of the effective depth, so pinning an area here would pin the
        // cover rather than the clause - which is what this case did, with its expected values computed before the
        // engine refused to default a cover at all. So the floors are pinned and each design is held to its own.
        assertEquals(565.4867, ECP2025FootingRules.MIN_BARS_AS_PER_M, 0.0)
        assertEquals(628.3185, ECP2025FootingRules.MIN_BARS_AS_PER_M_STRIP_10MM, 0.0)
        val five = StripFootingEngine.design(input(StripFootingEngine.MinSteelArrangement.FIVE_12))
        val eight = StripFootingEngine.design(input(StripFootingEngine.MinSteelArrangement.EIGHT_10))
        assertTrue(
            "the five-12 design must meet the clause's five-12 floor, got " + five.longitudinal.bottom.astRequired,
            five.longitudinal.bottom.astRequired >= 565.4867 - 1e-6
        )
        assertTrue(
            "the eight-10 design must meet the heavier floor the clause permits on a strip, got " + eight.longitudinal.bottom.astRequired,
            eight.longitudinal.bottom.astRequired >= 628.3185 - 1e-6
        )
        assertTrue(
            "the alternative can only add steel, never remove it",
            eight.longitudinal.bottom.astRequired >= five.longitudinal.bottom.astRequired
        )
    }

    @Test
    fun theNoteStatesTheFloorUsedAndPromisesNoFitTest() {
        val five = StripFootingEngine.design(input(StripFootingEngine.MinSteelArrangement.FIVE_12))
        val eight = StripFootingEngine.design(input(StripFootingEngine.MinSteelArrangement.EIGHT_10))
        val fiveNote = five.notes.first { it.startsWith("Minimum steel") }
        val eightNote = eight.notes.first { it.startsWith("Minimum steel") }
        assertTrue(fiveNote, fiveNote.contains("five 12 mm bars per metre"))
        assertTrue(eightNote, eightNote.contains("eight 10 mm bars per metre"))
        // The note used to say the alternative applied "where a 12 mm bar does not fit the strip". Nothing computed that
        // fit and the clause does not contain it: the arrangement is chosen, not fallen back to.
        assertTrue(fiveNote, !fiveNote.contains("does not fit"))
        assertTrue(eightNote, !eightNote.contains("does not fit"))
    }

    @Test
    fun aFormThatNamesNoArrangementGetsTheTwelveMillimetreFloor() {
        val parsed = StripFormParser.parse(
            StripFormParser.Form(
                length = "6000", width = "1200", thickness = "300", soil = "150", fcu = "25", fy = "360", cover = "",
                code = DesignCode.ECP, wallThickness = "", wallPu = "", wallPs = "",
                columns = listOf(StripFormParser.ColumnText("1500", "400", "400", "800", "500"))
            )
        )
        assertTrue("the form parses", parsed is StripFormParser.Parsed.Ok)
        assertEquals(
            StripFootingEngine.MinSteelArrangement.FIVE_12,
            (parsed as StripFormParser.Parsed.Ok).input.minSteelArrangement
        )
    }
}
