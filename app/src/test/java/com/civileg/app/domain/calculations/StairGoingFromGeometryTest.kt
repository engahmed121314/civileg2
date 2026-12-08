package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.StaircaseDesign
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.base.StaircaseResult
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The going is the one the entered geometry gives, on every path and in every engine, and the page says when the app
 * chose it rather than the engineer.
 *
 * Hand case for the auto path, rise 3.00 m over a 3.00 m span: no division satisfies both limits (G >= 250 needs at
 * most 13 risers, R <= 180 needs at least 17), so the app falls back to its seed riser and the flight comes out at 17
 * risers / 16 treads, R = 176.5 mm and G = 3000/16 = 187.5 mm. ACI and SBC used to print G = 250.0 - the clamp into
 * 250..300 - and pass the "Going limit" row, with the run 16 x 250 = 4000 mm against a 3000 mm span. The row now
 * reports 187.5 mm and fails, the adopted run is the entered span, and the page says both that the going was derived
 * and that no division satisfied the limits.
 */
class StairGoingFromGeometryTest {

    private val lanes: List<Pair<String, StaircaseDesign>> = listOf(
        "ECP" to ECPStaircase(), "ACI" to ACIStaircase(), "SBC" to SBCStaircase()
    )

    private fun input(
        span: Double = 3.0, rise: Double = 3.0, riserCount: Int = 0, going: Double = 0.0
    ) = StaircaseInput(
        span = span, totalRise = rise, stairWidth = 1.2, waistThickness = 150.0, fcu = 30.0, fy = 420.0,
        riserCount = riserCount, going = going
    )

    private fun goingRow(r: StaircaseResult) = r.safetyChecks.first { it.name.startsWith("Going") }

    @Test fun autoGoingIsTheEnteredSpanDividedIntoTheTreads() {
        for ((name, lane) in lanes) {
            val r = lane.designStaircase(input())
            assertEquals("$name: going is the run divided into the treads", 3000.0 / r.numberOfTreads, r.going, 1e-6)
            assertEquals("$name: the adopted run is the entered span", 3000.0, r.adoptedRunMm, 1e-6)
            assertEquals("$name: the analysis span is the entered span", 3.0, r.analysisSpanM, 1e-9)
            assertEquals("$name: the Going row reports the going it prints", r.going, goingRow(r).value, 1e-9)
            assertFalse("$name: a 187.5 mm going fails the 250 mm row", goingRow(r).isSafe)
        }
    }

    @Test fun riserCountOnlyDerivesTheGoingFromTheSpanToo() {
        for ((name, lane) in lanes) {
            val r = lane.designStaircase(input(span = 3.0, rise = 2.8, riserCount = 17))
            assertEquals("$name: 17 risers give 16 treads", 16, r.numberOfTreads)
            assertEquals("$name: going is span / treads, not a comfort ideal", 3000.0 / 16, r.going, 1e-6)
            assertEquals("$name: the run is the entered span", 3000.0, r.adoptedRunMm, 1e-6)
            assertFalse("$name: 187.5 mm is below the 250 mm minimum", goingRow(r).isSafe)
        }
    }

    @Test fun enteredGoingIsReportedAsEnteredAndNeverReDerived() {
        for ((name, lane) in lanes) {
            val r = lane.designStaircase(input(span = 4.4, rise = 2.8, riserCount = 16, going = 200.0))
            assertEquals("$name: the entered going is the reported going", 200.0, r.going, 1e-9)
            assertFalse("$name: 200 mm fails the 250 mm row", goingRow(r).isSafe)
            assertFalse(
                "$name: no derived-going note when the engineer entered it",
                r.codeNotes.any { it.contains("derived from the entered span") }
            )
        }
    }

    @Test fun theAnalysisSpanIsTheLargerOfTheEnteredSpanAndTheAdoptedRun() {
        for ((name, lane) in lanes) {
            val r = lane.designStaircase(input(span = 3.0, rise = 2.8, riserCount = 17, going = 300.0))
            assertEquals("$name: 16 treads of 300 mm is a 4800 mm run", 4800.0, r.adoptedRunMm, 1e-6)
            assertEquals("$name: the analysis uses the larger span", 4.8, r.analysisSpanM, 1e-9)
            assertTrue(
                "$name: the page says which span the analysis used",
                r.codeNotes.any { it.contains("analysis uses the larger") }
            )
        }
    }

    @Test fun thePageSaysWhenTheGoingWasDerivedAndWhenNoDivisionWasCompliant() {
        for ((name, lane) in lanes) {
            val r = lane.designStaircase(input())
            assertTrue(
                "$name: the page says the going was derived from the span",
                r.codeNotes.any { it.contains("derived from the entered span") }
            )
            assertTrue(
                "$name: the page says no division satisfied both limits",
                r.codeNotes.any { it.contains("fallback division") }
            )
        }
    }

    @Test fun aCompliantAutoDivisionCarriesNeitherStatement() {
        for ((name, lane) in lanes) {
            val r = lane.designStaircase(input(span = 4.5, rise = 2.8))
            assertEquals("$name: the run is the entered span", 4500.0, r.adoptedRunMm, 0.5)
            assertTrue("$name: 281 mm going passes the 250 mm row", goingRow(r).isSafe)
            assertFalse(
                "$name: no fallback note when a compliant division exists",
                r.codeNotes.any { it.contains("fallback division") }
            )
            assertFalse(
                "$name: no adopted-run note when the run is the span",
                r.codeNotes.any { it.contains("analysis uses the larger") }
            )
        }
    }
}
