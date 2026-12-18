package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every column verdict has words.
 *
 * ColumnScreen mapped ColumnStatus.PRELIMINARY to an empty string, so an incomplete column printed no verdict at all -
 * the app threw away the one thing it knew. The screen now prints a string resource for it; this pins the other half,
 * that no status carries a blank label, so the same defect cannot reappear at the enum.
 */
class ColumnStatusLabelTest {

    @Test
    fun `no column status carries a blank label`() {
        ColumnStatus.values().forEach { status ->
            assertTrue("$status has no label", status.label.isNotBlank())
        }
    }

    @Test
    fun `the three verdicts are three different words`() {
        val labels = ColumnStatus.values().map { it.label }
        assertEquals(labels.size, labels.distinct().size)
    }
}
