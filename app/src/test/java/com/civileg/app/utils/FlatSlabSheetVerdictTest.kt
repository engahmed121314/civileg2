package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The flat slab sheet's VERDICT line. The sheet is ASCII-only (ADR-009) and it is the document the engineer holds, so
 * the line either states the condition the engine recorded or names the checks that failed, and it never sends the
 * reader to another document. The engine's own sentence is used verbatim where there is one to use.
 */
class FlatSlabSheetVerdictTest {

    private val arabicReason = "لم تُستوفَ ECP 203-2025 6-2-5-5-a: نسبة البحر"

    @Test
    fun `the English mirror is printed verbatim when the result carries one`() {
        val line = FlatSlabSheetVerdict.line(
            reasonEn = "ECP 203-2025 6-2-5-5-a not met: panel aspect ratio",
            reason = arabicReason,
            isSafe = false,
            failing = emptyList()
        )
        assertEquals("VERDICT: ECP 203-2025 6-2-5-5-a not met: panel aspect ratio", line)
    }

    @Test
    fun `without a mirror a printable reason is printed as it stands`() {
        val line = FlatSlabSheetVerdict.line(
            reasonEn = null,
            reason = "ECP 203-2025 6-2-5-5-a not met: panel aspect ratio",
            isSafe = false,
            failing = emptyList()
        )
        assertEquals("VERDICT: ECP 203-2025 6-2-5-5-a not met: panel aspect ratio", line)
    }

    @Test
    fun `a reason the sheet cannot print states the condition and stays ASCII`() {
        val line = FlatSlabSheetVerdict.line(reasonEn = null, reason = arabicReason, isSafe = false, failing = emptyList())
        assertEquals("VERDICT: THE METHOD DOES NOT APPLY TO THIS PANEL", line)
        assertTrue("the sheet is ASCII only", line.all { it.code < 128 })
    }

    @Test
    fun `a safe panel says so`() {
        assertEquals("VERDICT: SAFE", FlatSlabSheetVerdict.line(null, null, true, emptyList()))
    }

    @Test
    fun `a failed panel names the checks that failed`() {
        val line = FlatSlabSheetVerdict.line(null, null, false, listOf("Punching Shear", "Min. Thickness"))
        assertEquals("VERDICT: FAIL - Punching Shear, Min. Thickness", line)
        assertEquals("VERDICT: FAIL", FlatSlabSheetVerdict.line(null, null, false, emptyList()))
    }

    @Test
    fun `no branch sends the reader to another document`() {
        val lines = listOf(
            FlatSlabSheetVerdict.line("reason", arabicReason, false, emptyList()),
            FlatSlabSheetVerdict.line(null, "reason", false, emptyList()),
            FlatSlabSheetVerdict.line(null, arabicReason, false, emptyList()),
            FlatSlabSheetVerdict.line(null, null, true, emptyList()),
            FlatSlabSheetVerdict.line(null, null, false, listOf("Punching Shear"))
        )
        lines.forEach {
            assertTrue("pointer found in: $it", !it.contains("SEE PDF REPORT") && !it.contains("see the"))
        }
    }
}
