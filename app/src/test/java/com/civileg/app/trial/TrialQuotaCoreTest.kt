// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.trial

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TrialQuotaCoreTest {
    private class Mem(var s: TrialState? = null, val failWrites: Boolean = false) : CounterStore {
        override fun read() = s
        override fun write(state: TrialState) { if (failWrites) error("x"); s = state }
    }

    /** Fixed clock at epoch day 0, matching the default day of a bare TrialState. */
    private fun core(maxR: Int, maxD: Int, a: Mem, b: Mem, day: () -> Long = { 0L }) =
        TrialQuotaCore(maxR, maxD, a, b, day)

    @Test fun allowsTenReportsThenLocks() {
        val c = core(10, 10, Mem(), Mem())
        repeat(10) { assertNotNull(c.tryConsume(TrialKind.REPORT)) }
        assertNull(c.tryConsume(TrialKind.REPORT))
        assertEquals(0, c.remaining(TrialKind.REPORT))
        assertEquals(10, c.remaining(TrialKind.DRAWING))
    }

    @Test fun allowsTenDrawingsThenLocks() {
        val c = core(10, 10, Mem(), Mem())
        repeat(10) { assertNotNull(c.tryConsume(TrialKind.DRAWING)) }
        assertNull(c.tryConsume(TrialKind.DRAWING))
        assertEquals(10, c.remaining(TrialKind.REPORT))
    }

    @Test fun combinedExportCountsOneOfEach() {
        val c = core(10, 10, Mem(), Mem())
        c.tryConsume(TrialKind.REPORT); c.tryConsume(TrialKind.DRAWING)
        assertEquals(9, c.remaining(TrialKind.REPORT))
        assertEquals(9, c.remaining(TrialKind.DRAWING))
    }

    @Test fun higherValueWinsAndIsWrittenBack() {
        val a = Mem(TrialState(1, 0)); val b = Mem(TrialState(3, 2))
        val c = core(3, 2, a, b)
        assertNull(c.tryConsume(TrialKind.REPORT))
        assertEquals(TrialState(3, 2), a.s)
    }

    @Test fun wipingOneStoreDoesNotResetQuota() {
        val a = Mem(); val b = Mem()
        val c = core(3, 2, a, b)
        repeat(3) { c.tryConsume(TrialKind.REPORT) }
        a.s = null
        assertEquals(0, c.remaining(TrialKind.REPORT))
        assertEquals(TrialState(3, 0), a.s)
    }

    @Test fun failingStoreStillCountsInOther() {
        val c = core(3, 2, Mem(failWrites = true), Mem())
        repeat(3) { assertNotNull(c.tryConsume(TrialKind.REPORT)) }
        assertNull(c.tryConsume(TrialKind.REPORT))
    }

    @Test fun countersResetOnANewDay() {
        var day = 0L
        val a = Mem(); val b = Mem()
        val c = core(10, 10, a, b) { day }
        repeat(10) { c.tryConsume(TrialKind.REPORT) }
        assertNull(c.tryConsume(TrialKind.REPORT))
        day = 1L
        assertEquals(10, c.remaining(TrialKind.REPORT))
        assertNotNull(c.tryConsume(TrialKind.REPORT))
        assertEquals(TrialState(1, 0, 1L), a.s)
        assertEquals(TrialState(1, 0, 1L), b.s)
    }

    @Test fun yesterdaysHigherValueDoesNotCarryOver() {
        val a = Mem(TrialState(10, 10, day = 0L)); val b = Mem()
        val c = core(10, 10, a, b) { 1L }
        assertEquals(10, c.remaining(TrialKind.REPORT))
        assertEquals(10, c.remaining(TrialKind.DRAWING))
    }

    @Test fun sameDayMergeStillUsesHigherValue() {
        var day = 5L
        val a = Mem(TrialState(7, 0, day = 5L)); val b = Mem()
        val c = core(10, 10, a, b) { day }
        assertEquals(3, c.remaining(TrialKind.REPORT))
        assertEquals(TrialState(7, 0, 5L), b.s)
    }
}
