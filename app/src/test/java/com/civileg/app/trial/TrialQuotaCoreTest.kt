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

    @Test fun allowsThreeReportsThenLocks() {
        val c = TrialQuotaCore(3, 2, Mem(), Mem())
        repeat(3) { assertNotNull(c.tryConsume(TrialKind.REPORT)) }
        assertNull(c.tryConsume(TrialKind.REPORT))
        assertEquals(0, c.remaining(TrialKind.REPORT))
        assertEquals(2, c.remaining(TrialKind.DRAWING))
    }

    @Test fun allowsTwoDrawingsThenLocks() {
        val c = TrialQuotaCore(3, 2, Mem(), Mem())
        assertNotNull(c.tryConsume(TrialKind.DRAWING))
        assertNotNull(c.tryConsume(TrialKind.DRAWING))
        assertNull(c.tryConsume(TrialKind.DRAWING))
        assertEquals(3, c.remaining(TrialKind.REPORT))
    }

    @Test fun combinedExportCountsOneOfEach() {
        val c = TrialQuotaCore(3, 2, Mem(), Mem())
        c.tryConsume(TrialKind.REPORT); c.tryConsume(TrialKind.DRAWING)
        assertEquals(2, c.remaining(TrialKind.REPORT))
        assertEquals(1, c.remaining(TrialKind.DRAWING))
    }

    @Test fun higherValueWinsAndIsWrittenBack() {
        val a = Mem(TrialState(1, 0)); val b = Mem(TrialState(3, 2))
        val c = TrialQuotaCore(3, 2, a, b)
        assertNull(c.tryConsume(TrialKind.REPORT))
        assertEquals(TrialState(3, 2), a.s)
    }

    @Test fun wipingOneStoreDoesNotResetTrial() {
        val a = Mem(); val b = Mem()
        val c = TrialQuotaCore(3, 2, a, b)
        repeat(3) { c.tryConsume(TrialKind.REPORT) }
        a.s = null
        assertEquals(0, c.remaining(TrialKind.REPORT))
        assertEquals(TrialState(3, 0), a.s)
    }

    @Test fun failingStoreStillCountsInOther() {
        val c = TrialQuotaCore(3, 2, Mem(failWrites = true), Mem())
        repeat(3) { assertNotNull(c.tryConsume(TrialKind.REPORT)) }
        assertNull(c.tryConsume(TrialKind.REPORT))
    }
}
