package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The master BBS page answers "what did each saved design do in this schedule". These tests pin the three outcomes
 * apart, and pin the two defects the page had: a beam banner counted from the existence of beams, and an empty state
 * that printed nothing at all for a project with one beam in it.
 */
class MasterBbsPlanTest {

    private fun entry(mark: String) = BbsEntry(
        memberMark = mark,
        barMark = "01",
        diameter = 16,
        shapeCode = 0,
        count = 2,
        lengthA = 1000.0,
        totalLengthPerBar = 2000.0,
        totalWeightKg = 6.31
    )

    @Test
    fun `one scheduled beam and one refused beam names the refused one, not zero and not two`() {
        val plan = MasterBbsPlan.plan(listOf("B1" to "BEAM", "B2" to "BEAM")) { index ->
            when (index) {
                0 -> MasterBbsPlan.Outcome.Rows(listOf(entry("B1")))
                else -> throw IllegalStateException("stored beam result could not be read")
            }
        }

        assertEquals(listOf("B2"), plan.beamsWithoutRows)
        assertEquals(1, plan.beamsWithoutRows.size)
        assertEquals(1, plan.combined.size)
        assertEquals(1, plan.dropped.size)
        assertEquals(MasterBbsPlan.SkipReason.UNREADABLE, plan.dropped.single().reason)
        assertEquals("B2", plan.dropped.single().name)
    }

    @Test
    fun `a type this page does not schedule says so and is not counted as dropped`() {
        val plan = MasterBbsPlan.plan(listOf("S1" to "SLAB")) { MasterBbsPlan.Outcome.NotScheduled }

        assertTrue(plan.beamsWithoutRows.isEmpty())
        assertTrue(plan.dropped.isEmpty())
        assertEquals(MasterBbsPlan.SkipReason.NOT_SCHEDULED, plan.otherSkipped.single().reason)
        assertEquals("S1", plan.otherSkipped.single().name)
        assertTrue(plan.combined.isEmpty())
    }

    @Test
    fun `a generator that runs and returns no rows is carried as its own reason`() {
        val plan = MasterBbsPlan.plan(listOf("C1" to "COLUMN")) {
            MasterBbsPlan.Outcome.Rows(emptyList())
        }

        assertEquals(MasterBbsPlan.SkipReason.NO_ROWS, plan.otherSkipped.single().reason)
        assertTrue(plan.dropped.isNotEmpty())
    }

    @Test
    fun `a single beam with no rows still asks the page for a message`() {
        // The case the app is used in, and the case the old condition `designCount == 0 || beamsWithoutSchedule == 0`
        // answered with a blank page: one design, and it contributes nothing.
        val plan = MasterBbsPlan.plan(listOf("B1" to "BEAM")) {
            MasterBbsPlan.Outcome.Rows(emptyList())
        }

        assertEquals(listOf("B1"), plan.beamsWithoutRows)
        assertEquals(MasterBbsPlan.EmptyState.NO_ROWS, MasterBbsPlan.emptyState(plan))
    }

    @Test
    fun `empty state distinguishes a project with no designs from one where none contributes`() {
        val none = MasterBbsPlan.plan(emptyList()) { error("not called") }
        assertEquals(MasterBbsPlan.EmptyState.NO_DESIGNS, MasterBbsPlan.emptyState(none))

        val contributing = MasterBbsPlan.plan(listOf("B1" to "BEAM")) {
            MasterBbsPlan.Outcome.Rows(listOf(entry("B1")))
        }
        assertEquals(MasterBbsPlan.EmptyState.NONE, MasterBbsPlan.emptyState(contributing))
        assertTrue(contributing.skipped.isEmpty())
    }
}
