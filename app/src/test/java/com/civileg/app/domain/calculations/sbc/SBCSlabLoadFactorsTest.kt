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
 * page does not record, so it is off unless asked for by name.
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
        assertFalse(ld.text.contains("1.2D"))
    }

    @Test
    fun `the special inspection reduction is off unless asked for, and then it says why`() {
        val reduced = SBCSlabCommon.loads(7.0, 3.0, LoadCombination.DEAD_LIVE, specialInspection = true)
        assertEquals(1.2 * 7.0 + 1.6 * 3.0, reduced.wu, 1e-9)
        assertTrue(reduced.text.contains("note 1 to Eq 5.3.1b"))
        assertTrue(reduced.text.contains("special inspection professional"))
        // the condition in Arabic as well, because the same row reaches the Arabic page
        assertTrue(reduced.text.contains("مهندس فحص خاص معتمد"))
    }

    @Test
    fun `dead only is 1_4D, Eq 5_3_1a`() {
        val ld = SBCSlabCommon.loads(7.0, 3.0, LoadCombination.DEAD_ONLY)
        assertEquals(9.8, ld.wu, 1e-9)
        assertTrue(ld.text.contains("Eq 5.3.1a"))
    }
}
