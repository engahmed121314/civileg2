package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The footing report entry for checks that could not run: absent when all ran, otherwise its heading describes the content and carries no status word. */
class FootingNotCoveredEntryTest {
    @Test
    fun noReasonsMeansNoEntry() {
        assertTrue("row: every check ran, so the report carries no extra entry", footingNotCoveredEntry(emptyList()).isEmpty())
    }

    @Test
    fun reasonsAreJoinedUnderOneHeadingWithoutTheBannedLabel() {
        val m = footingNotCoveredEntry(listOf("Column 1: reason A", "Column 2: reason B"))
        assertEquals("row: one entry", 1, m.size)
        val (key, value) = m.entries.single().toPair()
        assertEquals("row: both reasons are printed, in order, joined by a semicolon", "Column 1: reason A; Column 2: reason B", value)
        assertFalse("row: heading is not the banned label", key.contains("assessed", ignoreCase = true))
    }
}

/** The "Is Safe" row has a third state: a check that never ran must not read YES, and must not read NO either. */
class FootingSafeRowTextTest {
    @Test
    fun unrunCheckWithNoComputedFailureIsPreliminaryWithItsReason() {
        assertEquals("row: no computed failure, one check did not run", "PRELIMINARY: reason A", footingSafeRowText(true, listOf("reason A")))
    }

    @Test
    fun computedFailureStillReadsNoWhateverElseDidNotRun() {
        assertEquals("row: a computed failure outranks the unrun check", "NO", footingSafeRowText(false, listOf("reason A")))
    }

    @Test
    fun everyCheckRanAndPassedReadsYes() {
        assertEquals("row: nothing is outstanding", "YES", footingSafeRowText(true, emptyList()))
    }
}
