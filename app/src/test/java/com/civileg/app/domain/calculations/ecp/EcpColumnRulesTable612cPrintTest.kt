package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Table 6-12-ج, read off printed page 6-54 (scan PDF page 245).
 *
 * The print gives one ratio row, Pu(applied)/Pu, with four columns - "<=0.40", 0.6, 0.8, 1.0 - and one alpha_c row:
 * 1.20, 1.25, 1.3, 1.40. The page carries no note on interpolation and no column above 1.0.
 *
 * So the check here is not whether the code may interpolate; it is whether the code steps the row the print gives, at
 * the values the print gives. It does: the tabulated values are the print's, and a demand between two printed columns
 * takes the lower column's alpha_c, which is the conservative side of the table because a smaller alpha makes the
 * interaction sum of Eq 6-47 larger.
 */
class EcpColumnRulesTable612cPrintTest {

    @Test
    fun `the four printed columns are the printed values`() {
        assertEquals("column <=0.40", 1.20, EcpColumnRules.alphaN(0.40), 1e-12)
        assertEquals("column 0.6", 1.25, EcpColumnRules.alphaN(0.6), 1e-12)
        assertEquals("column 0.8", 1.30, EcpColumnRules.alphaN(0.8), 1e-12)
        assertEquals("column 1.0", 1.40, EcpColumnRules.alphaN(1.0), 1e-12)
    }

    @Test
    fun `a demand between two printed columns takes the lower column`() {
        assertEquals(1.20, EcpColumnRules.alphaN(0.41), 1e-12)
        assertEquals(1.20, EcpColumnRules.alphaN(0.59), 1e-12)
        assertEquals(1.25, EcpColumnRules.alphaN(0.61), 1e-12)
        assertEquals(1.25, EcpColumnRules.alphaN(0.79), 1e-12)
        assertEquals(1.30, EcpColumnRules.alphaN(0.81), 1e-12)
        assertEquals(1.30, EcpColumnRules.alphaN(0.99), 1e-12)
    }

    @Test
    fun `below the first column and above the last, the table's end value holds`() {
        // The print's first column is "<=0.40", so every ratio below it reads 1.20. There is no column above 1.0, so
        // 1.40 is the last value the table holds and nothing is extrapolated past it.
        assertEquals(1.20, EcpColumnRules.alphaN(0.0), 1e-12)
        assertEquals(1.20, EcpColumnRules.alphaN(0.25), 1e-12)
        assertEquals(1.40, EcpColumnRules.alphaN(1.2), 1e-12)
    }
}
