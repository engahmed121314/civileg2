package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SBC lane's Reference Equations rows, checked against the engine they describe.
 *
 * Two rules: every row names the clause the SBC engine cites where it applies that formula, and no ECP formula
 * reaches this lane. The ECP rows are asserted from the other side in the screen itself, where they live.
 */
class SbcFormulaRowsTest {

    private val rows = SbcFormulaRows.rows()

    @Test
    fun `every row carries a clause number`() {
        assertEquals("the card is the five formulas the SBC engine applies", 5, rows.size)
        rows.forEach { row ->
            assertTrue("row names a clause: '$row'", Regex("""\b12-\d\d\b|\b12\.\d""").containsMatchIn(row))
        }
    }

    @Test
    fun `the rows are the ones the engine implements`() {
        val text = rows.joinToString(" | ")
        assertTrue("base shear V = Cs W", text.contains("V = Cs × W"))
        assertTrue("seismic response coefficient", text.contains("Cs = SDS / (R/Ie)"))
        assertTrue("period Ta = Ct hn^x", text.contains("Ta = Ct hn^x"))
        assertTrue("vertical distribution with k", text.contains("Fx = wx hx^k"))
        assertTrue("story shear", text.contains("Vx = Σ Fx"))
    }

    @Test
    fun `no ECP formula appears on this lane`() {
        val forbidden = listOf(
            "Sd(T",          // the ECP design-spectrum form
            "Ct * H^0.75",   // the ECP period rule
            "W * λ",         // the ECP base-shear form
            "8-13",          // ECP 201 base-shear equation
            "Table B-1",     // ECP 201 zones
            "Table B-3",     // ECP 201 soil
            "λ"              // ECP lambda
        )
        for (row in rows) {
            for (bad in forbidden) {
                assertTrue("ECP text '$bad' on the SBC card: '$row'", !row.contains(bad))
            }
        }
    }

    @Test
    fun `the rows carry no clause the engine does not cite`() {
        // 12.8.5 (overturning) is not cited anywhere in SBC301SeismicElf: the engine computes the moment at :287
        // without a clause, so the row is absent rather than labelled with a clause from a code book.
        val text = rows.joinToString(" | ")
        assertTrue("no overturning row", !text.contains("Mo ="))
        assertTrue("no 12.8.5 claim", !text.contains("12.8.5"))
        assertTrue("no Chapter 21 claim", !text.contains("Chapter 21"))
    }

    @Test
    fun `the rows are English with no Arabic and no blank line`() {
        rows.forEach { row ->
            assertTrue("blank row", row.isNotBlank())
            assertTrue("Arabic in an English card: '$row'", row.none { it.code in 0x0600..0x06FF })
        }
    }
}
