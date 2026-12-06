package com.civileg.app.domain.calculations

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import com.civileg.app.domain.calculations.sbc.SBCFlatSlab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Positive side of the sheet-language guard for flat slabs. The two inputs are hand-checkable:
 * fcu 15 is below the 20 MPa the ECP check recommends, and fy 600 is above the 550 MPa ceiling the
 * 318-based check allows. Each must warn, and the export must carry the warning in English.
 */
class FlatSlabWarningExportTest {

    private fun assertExportsEnglish(warnings: List<String>, warningsEn: List<String>, mustContain: String) {
        assertTrue("the worked case must warn at all, or this test proves nothing", warnings.isNotEmpty())
        assertEquals("one English string per warning", warnings.size, warningsEn.size)
        val exported = exportWarnings(warnings, warningsEn)
        assertEquals("the export keeps every warning", warnings.size, exported.size)
        // The warning that says this must be the same slot in both lists, not any slot: the export is parallel to the
        // warnings, so a warning that moved to another check's slot satisfied the old any {}.
        // The slot is looked up in warningsEn, not in warnings: exportWarnings prints warningsEn when the two lists are
        // the same length, and warnings itself is the localized list (Arabic in the Arabic build), so an English needle
        // in it finds nothing. The guard below checks the exported list, which is the right scope for its name; it does
        // not claim anything about the engine's own list.
        val at = warningsEn.indexOfFirst { it.contains(mustContain) }
        assertTrue("no English warning carries $mustContain in $warningsEn", at >= 0)
        assertEquals("the exported warning at the same slot", sheetAscii(warningsEn[at]), exported[at])
        assertFalse("no exported warning may carry Arabic characters: $exported",
            exported.any { w -> w.any { it.code in 0x0600..0x06FF } })
        assertFalse("the sheet is plain ASCII: $exported", exported.any { w -> w.any { it.code > 127 } })
    }

    /** The five symbols are spelled out and nothing else changes. */
    @Test
    fun sheetAsciiSpellsOutTheFiveSymbols() {
        assertEquals("a >= b <= c - d - e x f", sheetAscii("a ≥ b ≤ c – d — e × f"))
        assertEquals("plain text 1.5 kN/m2", sheetAscii("plain text 1.5 kN/m2"))
    }

    @Test
    fun ecpFlatSlabExportsItsWarningsInEnglish() {
        val res = ECPFlatSlab().design(FlatSlabInput(fcu = 15.0))
        assertExportsEnglish(res.warnings, res.warningsEn.orEmpty(), "fcu >= 20 MPa recommended")
    }

    @Test
    fun sbcFlatSlabExportsItsWarningsInEnglish() {
        val res = SBCFlatSlab().design(FlatSlabInput(fy = 600.0))
        assertExportsEnglish(res.warnings, res.warningsEn.orEmpty(), "fy should be within 240-550 MPa")
    }
}
