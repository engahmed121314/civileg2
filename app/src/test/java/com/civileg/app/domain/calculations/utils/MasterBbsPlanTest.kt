package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The page's account of what did not make it into the project schedule.
 *
 * These tests are about the sentence, not the numbers: the combined schedule is BbsGenerator.combineProjectBbs over the
 * rows each design produced, unchanged. What is pinned here is that no design is silently absent, that a record fault, a
 * typed refusal, a failed generation and a scope note are four different sentences, that no exception's own text can
 * reach the page, and that a one-beam project asks for a message.
 */
class MasterBbsPlanTest {

    private fun entry(mark: String, count: Int = 4, dia: Int = 16) = BbsEntry(
        memberMark = mark,
        barMark = "1",
        diameter = dia,
        shapeCode = 0,
        count = count,
        lengthA = 5000.0,
        totalLengthPerBar = 5000.0,
        totalWeightKg = count * 5000.0 / 1000.0 * (16.0 * 16.0 / 162.0)
    )

    @Test
    fun `one scheduled column and one beam names the beam once, not zero and not two`() {
        val plan = MasterBbsPlan.plan(listOf("C1" to "COLUMN", "B1" to "BEAM")) { index ->
            if (index == 0) MasterBbsPlan.Outcome.Rows(listOf(entry("C1")))
            else MasterBbsPlan.Outcome.BeamNotIssued
        }

        assertEquals(2, plan.designCount)
        assertEquals(1, plan.skipped.size)
        assertEquals("B1", plan.skipped[0].name)
        assertEquals(MasterBbsPlan.SkipReason.BEAM_NOT_ISSUED, plan.skipped[0].reason)
        assertTrue(plan.beamsNotInSchedule)
        assertEquals(1, plan.dropped.size)
        // The beam adds no rows: this page issues no beam schedule.
        assertEquals(listOf("C1"), plan.combined.map { it.memberMark })
    }

    @Test
    fun `a stored result that cannot be read is unreadable`() {
        val plan = MasterBbsPlan.plan(listOf("C1" to "COLUMN")) { throw MasterBbsPlan.Unreadable() }

        assertEquals(MasterBbsPlan.SkipReason.UNREADABLE, plan.skipped.single().reason)
        assertTrue(plan.combined.isEmpty())
    }

    @Test
    fun `a typed domain refusal is refused, not unreadable and not failed`() {
        val plan = MasterBbsPlan.plan(listOf("C1" to "COLUMN")) { throw MasterBbsPlan.Refused() }

        assertEquals(MasterBbsPlan.SkipReason.REFUSED, plan.skipped.single().reason)
        assertTrue(plan.combined.isEmpty())
    }

    @Test
    fun `an unexpected error is failed and its own text never reaches the page`() {
        val raw = "RAW-EXCEPTION-TEXT-42: field 'width' of /data/app/design.json"
        val plan = MasterBbsPlan.plan(listOf("C1" to "COLUMN")) { throw IllegalStateException(raw) }

        val skipped = plan.skipped.single()
        assertEquals(MasterBbsPlan.SkipReason.FAILED, skipped.reason)
        // The control: nothing the plan carries reproduces the exception's sentence, so no card can print it.
        assertFalse(skipped.toString().contains("RAW-EXCEPTION-TEXT-42"))
        assertFalse(skipped.toString().contains("design.json"))
        assertFalse(plan.skipped.toString().contains("RAW-EXCEPTION-TEXT-42"))
        assertTrue(plan.combined.isEmpty())
    }

    @Test
    fun `a type this page does not schedule says so and is not counted as dropped`() {
        val plan = MasterBbsPlan.plan(listOf("S1" to "SLAB", "C1" to "COLUMN")) { index ->
            if (index == 0) MasterBbsPlan.Outcome.NotScheduled
            else MasterBbsPlan.Outcome.Rows(listOf(entry("C1")))
        }

        assertEquals(MasterBbsPlan.SkipReason.NOT_SCHEDULED, plan.skipped[0].reason)
        assertTrue(plan.dropped.isEmpty())
        assertFalse(plan.beamsNotInSchedule)
    }

    @Test
    fun `a generator that runs and returns no rows is carried as its own reason`() {
        val plan = MasterBbsPlan.plan(listOf("F1" to "FOOTING")) { MasterBbsPlan.Outcome.Rows(emptyList()) }

        assertEquals(MasterBbsPlan.SkipReason.NO_ROWS, plan.skipped.single().reason)
        assertTrue(plan.combined.isEmpty())
    }

    @Test
    fun `a beam whose record cannot be read is unreadable and still raises the banner`() {
        val plan = MasterBbsPlan.plan(listOf("B1" to "BEAM")) { throw MasterBbsPlan.Unreadable() }

        assertEquals(MasterBbsPlan.SkipReason.UNREADABLE, plan.skipped.single().reason)
        assertTrue(plan.beamsNotInSchedule)
    }

    @Test
    fun `a cancelled load is not a finding about a design`() {
        try {
            MasterBbsPlan.plan(listOf("C1" to "COLUMN")) {
                throw java.util.concurrent.CancellationException("cancelled")
            }
            fail("a cancellation must pass through the plan")
        } catch (expected: java.util.concurrent.CancellationException) {
            // expected
        }
    }

    @Test
    fun `a single beam project asks the page for a message`() {
        val plan = MasterBbsPlan.plan(listOf("B1" to "BEAM")) { MasterBbsPlan.Outcome.BeamNotIssued }

        // This is the case the old condition `designCount == 0 || beamsWithoutSchedule == 0` printed nothing for.
        assertEquals(MasterBbsPlan.EmptyState.NO_ROWS, MasterBbsPlan.emptyState(plan))
        assertTrue(plan.combined.isEmpty())
        assertTrue(plan.beamsNotInSchedule)
        assertEquals(MasterBbsPlan.SkipReason.BEAM_NOT_ISSUED, plan.skipped.single().reason)
    }

    @Test
    fun `empty state distinguishes a project with no designs from one where none contributes`() {
        val none = MasterBbsPlan.plan(emptyList()) { MasterBbsPlan.Outcome.NotScheduled }
        assertEquals(MasterBbsPlan.EmptyState.NO_DESIGNS, MasterBbsPlan.emptyState(none))

        val contributes = MasterBbsPlan.plan(listOf("C1" to "COLUMN")) {
            MasterBbsPlan.Outcome.Rows(listOf(entry("C1")))
        }
        assertEquals(MasterBbsPlan.EmptyState.NONE, MasterBbsPlan.emptyState(contributes))
    }

    @Test
    fun `the combined schedule is the same rows the generators produced, in the same order`() {
        val plan = MasterBbsPlan.plan(listOf("C1" to "COLUMN", "B1" to "BEAM", "F1" to "FOOTING")) { index ->
            when (index) {
                0 -> MasterBbsPlan.Outcome.Rows(listOf(entry("C1")))
                1 -> MasterBbsPlan.Outcome.BeamNotIssued
                else -> MasterBbsPlan.Outcome.Rows(listOf(entry("F1", dia = 12)))
            }
        }

        assertEquals(listOf("C1", "F1"), plan.combined.map { it.memberMark })
    }

    @Test
    fun `rows that are the same shape and diameter are still merged across members, as before`() {
        val plan = MasterBbsPlan.plan(listOf("C1" to "COLUMN", "F1" to "FOOTING")) { index ->
            if (index == 0) MasterBbsPlan.Outcome.Rows(listOf(entry("C1", count = 4)))
            else MasterBbsPlan.Outcome.Rows(listOf(entry("F1", count = 6)))
        }

        // combineProjectBbs groups by diameter, shape and cut, so two members with the same bar are one row carrying
        // the first member mark. Unchanged by this change, and pinned so the plan cannot move it by accident.
        assertEquals(1, plan.combined.size)
        assertEquals("C1", plan.combined[0].memberMark)
        assertEquals(10, plan.combined[0].count)
    }
}
