// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * معاملات التحميل على صفحات البلاطات السعودية: 1.4D + 1.7L هي الافتراضية.
 *
 * SBC 304 Table 5.3.1: Eq (5.3.1a) is U = 1.4D; Eq (5.3.1b) is U = 1.4D + 1.7L + 0.5(Lr or R), and this
 * page has no roof live or rain input. The reduced 1.2D + 1.6L of note 1 to (5.3.1b) applies only when a
 * special inspection professional is employed and approved by the authority having jurisdiction, which the
 * page does not record, so the table's factors are the only ones this function can produce and the condition
 * is printed with the row instead of being offered as an input.
 */
class SBCSlabLoadFactorsTest {

    @Test
    fun `dead and live is 1_4D + 1_7L by default`() {
        val ld = SBCSlabCommon.loads(7.0, 3.0, LoadCombination.DEAD_LIVE)
        assertEquals(1.4 * 7.0 + 1.7 * 3.0, ld.wu, 1e-9)
        assertEquals(14.9, ld.wu, 1e-9)
        assertEquals(10.0, ld.ws, 1e-9)
        assertTrue(ld.text.contains("1.4D + 1.7L"))
        assertTrue(ld.text.contains("Eq 5.3.1b"))
        // The row names the reduced combination to say it is not used, so the string "1.2D" does appear: what must
        // not appear is a computed reduced load. The old assertion was assertFalse(text.contains("1.2D")), which
        // only passed because the row used to say nothing about note 1 at all.
        assertFalse(ld.text.contains("wu = 1.2D"))
    }

    @Test
    fun `the row prints the note-1 condition instead of offering it as an input`() {
        // This test used to call loads(..., specialInspection = true) and assert the reduced 1.2D + 1.6L row and its
        // note. That argument was a load-factor switch nothing could set: no screen, no view model, no other caller.
        // A test that keeps it alive defends the switch, so what it asserts now is the invariant that replaced it:
        // the table's own factors are the only row this function can produce, and the condition is information on
        // that row, in both languages, because the same row reaches the Arabic page.
        val ld = SBCSlabCommon.loads(7.0, 3.0, LoadCombination.DEAD_LIVE)
        assertEquals(1.4 * 7.0 + 1.7 * 3.0, ld.wu, 1e-9)
        assertTrue(ld.text.contains("note 1 to Eq 5.3.1b"))
        assertTrue(ld.text.contains("special inspection professional"))
        assertTrue(ld.text.contains("مهندس فحص خاص معتمد"))
        // The sheet's code-acceptance gate reads the notes for this word, so an informational row must not carry it.
        assertFalse(ld.text.contains("unverified", ignoreCase = true))
    }

    @Test
    fun `dead only is 1_4D, Eq 5_3_1a`() {
        val ld = SBCSlabCommon.loads(7.0, 3.0, LoadCombination.DEAD_ONLY)
        assertEquals(9.8, ld.wu, 1e-9)
        assertTrue(ld.text.contains("Eq 5.3.1a"))
    }
}
