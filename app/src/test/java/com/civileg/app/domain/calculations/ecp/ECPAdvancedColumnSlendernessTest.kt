package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.AdvancedColumnResult
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.ui.compose.components.drawings.advancedColumnDrawingSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Input-change test for the ECP advanced column page: every case holds the section and the loads and moves only
 * the unsupported length, and what it asserts is the state that is new on this page, the column crossing the
 * ECP 203 6-4-5-a Table 6-8 ceiling.
 *
 * The row counts are asserted as well as the verdicts, and the failing row is asserted to be the axis that went
 * over rather than any row: a page that fails for the wrong reason would pass a verdict-only test.
 */
class ECPAdvancedColumnSlendernessTest {

    private fun run(section: ColumnType, lengthM: Double) = ECPAdvancedColumn().designAdvancedColumn(
        columnType = section,
        fcu = 30.0, fy = 420.0, axialLoad = 1500.0, momentX = 50.0, momentY = 0.0,
        unsupportedLength = lengthM,
        endConditions = ColumnEndConditions(EndCondition.PINNED, EndCondition.PINNED),
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR)
    )

    private val rectangle = ColumnType.Rectangular(300.0, 600.0)
    private val circle = ColumnType.Circular(600.0)

    /**
     * The ceiling verdict as a non-null Boolean. The engine reports null when the column is short: there is no
     * ceiling to be read against, which is what belowTheShortLimitThereIsNoCeilingAndNoCeilingRow asserts. So a
     * null here means the run was treated as a short column when the case under test says it is slender, and the
     * assertion should say that rather than fail on a Kotlin type mismatch.
     */
    private fun ceilingVerdict(r: AdvancedColumnResult): Boolean =
        r.withinSlendernessCeiling
            ?: throw AssertionError("no ceiling verdict: this run was treated as a short column")

    @Test
    fun belowTheShortLimitThereIsNoCeilingAndNoCeilingRow() {
        for (length in listOf(2.0, 3.0)) {
            val r = run(rectangle, length)
            assertFalse("L=$length is a short column", r.isSlender)
            assertNull("L=$length has no ceiling to be read against", r.slendernessCeiling)
            assertEquals("L=$length: no ceiling row", 0, r.safetyChecks.size)
        }
        for (length in listOf(3.0, 6.0)) {
            val r = run(circle, length)
            assertFalse("circular L=$length is a short column", r.isSlender)
            assertEquals("circular L=$length: no ceiling row", 0, r.safetyChecks.size)
        }
    }

    @Test
    fun aShortColumnSheetStillCarriesTheReinforcementRow() {
        val r = run(rectangle, 3.0)
        val sheet = advancedColumnDrawingSummary(r)
        assertEquals("the short-column sheet carries exactly the reinforcement row", 1, sheet.safetyChecks.size)
        val row = sheet.safetyChecks.single()
        assertEquals("As provided is the engine's own number", r.reinforcementResult.astProvided, row.calculated, 1e-9)
        assertEquals("As required is the engine's own number", r.reinforcementResult.astRequired, row.limit, 1e-9)
        assertEquals(row.calculated >= row.limit, row.passed)
    }

    @Test
    fun theRectangleGetsTwoCeilingRowsAndTheCircleGetsOne() {
        val rect = run(rectangle, 6.0)
        assertEquals("a rectangular section is read on two axes", 2, rect.safetyChecks.size)
        assertTrue(ceilingVerdict(rect))
        assertEquals(30.0, rect.slendernessCeiling!!, 1e-6)

        val circ = run(circle, 12.0)
        assertEquals("a circular section is read on lambda_D alone", 1, circ.safetyChecks.size)
        assertTrue(ceilingVerdict(circ))
        assertEquals(25.0, circ.slendernessCeiling!!, 1e-6)
    }

    @Test
    fun theFailingRowIsTheAxisThatWentOver() {
        val r = run(rectangle, 10.0)
        assertFalse(ceilingVerdict(r))
        val failed = r.safetyChecks.filter { !it.isSafe }
        assertEquals("exactly one row fails", 1, failed.size)
        val row = failed.single()
        assertTrue("the failing row is the Y axis, not any row: ${row.name}", row.name.contains("about Y"))
        assertTrue("the Y row is over its limit", row.calculated > row.limit)

        val other = r.safetyChecks.single { it.name.contains("about X") }
        assertTrue("the X axis is still inside the ceiling in the same run", other.isSafe)
        assertTrue(other.calculated <= other.limit)
    }

    @Test
    fun theCircleFailsOnLambdaDWhileTheReinforcementStillPasses() {
        val r = run(circle, 18.0)
        assertFalse(ceilingVerdict(r))
        assertTrue("the reinforcement check still passes: this is the case a reinforcement-only sheet would pass", r.reinforcementResult.isSafe)
        val row = r.safetyChecks.single()
        assertFalse(row.isSafe)
        assertTrue(row.calculated > row.limit)
    }

    @Test
    fun noRunReadsPassWhileTheColumnIsAboveTheCeiling() {
        val rectangleRuns = listOf(2.0, 3.0, 6.0, 8.0, 10.0, 12.0).map { run(rectangle, it) }
        val circleRuns = listOf(3.0, 6.0, 12.0, 18.0).map { run(circle, it) }

        for (r in rectangleRuns + circleRuns) {
            // A short run has no ceiling verdict at all (null), and this loop only asserts on refused runs.
            if (r.withinSlendernessCeiling == false) {
                val sheet = advancedColumnDrawingSummary(r)
                assertEquals("above the ceiling the sheet reads FAIL", "FAIL", sheet.safetyLabel)
                assertFalse(sheet.isSafe)
                assertTrue("a failed ceiling row is what makes it fail", sheet.listedChecksFailed)
            }
        }

        // The hard case on its own: reinforcement passes, the ceiling refuses, the sheet must still read FAIL.
        val hard = circleRuns.last()
        assertTrue(hard.reinforcementResult.isSafe)
        assertEquals("FAIL", advancedColumnDrawingSummary(hard).safetyLabel)
    }
}
