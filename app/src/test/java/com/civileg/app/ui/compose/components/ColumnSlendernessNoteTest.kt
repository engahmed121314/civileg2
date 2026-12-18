package com.civileg.app.ui.compose.components

import com.civileg.app.R
import com.civileg.app.domain.calculations.ecp.ECPColumn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The long-column note ends with the engine's own citation, "per ECP 203-2025 Table 6-7". The rule demanded "per ECP
 * 203 §4-2-3" at the end of the line, so the note never matched and the row printed in English inside an Arabic screen.
 * The test reads the recommendation out of a real slenderness check: 6000 / 300 = 20 against the Table 6-7 braced limit
 * of 15.
 */
class ColumnSlendernessNoteTest {

    private fun recommendation(effectiveLengthMm: Double): String =
        ECPColumn(40.0).checkSlenderness(
            effectiveLength = effectiveLengthMm, width = 300.0, depth = 300.0, isBraced = true
        ).recommendation

    @Test
    fun `the long column note is matched by its rule`() {
        val note = recommendation(6000.0)
        assertTrue("expected a long-column recommendation, was: $note", note.startsWith("Long column"))
        val rule = noteRules.firstOrNull { it.regex.find(note) != null }
        assertNotNull("no rule matches the long-column note the engine writes: $note", rule)
        assertEquals(R.string.note_col_long, rule!!.resId)
        val m = rule.regex.find(note)!!
        assertEquals("lambda = He / t", "20.0", m.groupValues[1])
        assertEquals("Table 6-7 braced limit", "15", m.groupValues[2])
    }

    @Test
    fun `the short column note is matched by its rule too`() {
        val note = recommendation(3000.0)
        assertTrue("expected a short-column recommendation, was: $note", note.startsWith("Short column"))
        val rule = noteRules.firstOrNull { it.regex.find(note) != null }
        assertNotNull("no rule matches the short-column note the engine writes: $note", rule)
        assertEquals(R.string.note_col_short, rule!!.resId)
    }
}
