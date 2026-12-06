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
