package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab.SbcCoverRow
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI advanced slab refuses to design when no exposure row is named, and takes its cover from the row when one is.
 *
 * The engine held a literal 20 mm cover at nine sites: right for exactly one row of SBC 304-CR-18 Table 20.6.1.3.1,
 * an unexposed slab with Dia 36 bars or smaller, and wrong for every other row the same page can be asked to design.
 * The row is now the caller's, and a caller that names none is refused at construction rather than designed against a
 * number the engine did not get.
 *
 * This file is the evidence for that: without the constructor parameter it does not compile, and with a silent
 * default in place of the refusal `namingNoRowIsRefused` fails on the assertion rather than on the compile.
 */
class ACIAdvancedSlabCoverRowRefusalTest {

    @Test
    fun namingNoRowIsRefused() {
        val e = assertThrows(IllegalArgumentException::class.java) { ACIAdvancedSlab(null) }
        val message = e.message ?: ""
        assertTrue("refusal must name the table: $message", message.contains("20.6.1.3.1"))
        assertTrue("refusal must name what is missing: $message", message.contains("coverRow"))
        assertTrue("refusal must say the engine has no default: $message", message.contains("no default"))
    }

    /**
     * Every printed row is accepted, so the cover a caller can name on the screen is a cover the engine will design
     * against. Guards the day a row is added to the table and a lookup in the engine forgets it.
     */
    @Test
    fun everyPrintedRowIsAccepted() {
        for (row in SbcCoverRow.entries) {
            assertNotNull("${row.name}: the engine takes the row it is given", ACIAdvancedSlab(row))
        }
    }
}
