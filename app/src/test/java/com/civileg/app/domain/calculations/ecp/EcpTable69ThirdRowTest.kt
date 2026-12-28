package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Table 6-9 of the print has three rows per shape. Two are indexed by the bracing condition; the third carries lambda
 * 30 (rectangular) or 23 (circular) at Pu,applied/Pu <= 0.30 with its column-state cell blank, so it belongs to
 * neither state and applies to both.
 *
 * The engine carried only the two state-indexed rows, so a column at a low axial ratio could never reach the extension
 * the table gives it: an unbraced column stayed at 25 where the table allows 30, and a circular one at 20 where it
 * allows 23. These tests pin all three rows on both shapes, and that the state-indexed row still governs a braced
 * column because it is the higher of the two.
 */
class EcpTable69ThirdRowTest {

    private fun lambda(circular: Boolean, braced: Boolean, ratio: Double) =
        EcpColumnRules.lambdaExtension(circular, braced, ratio)

    @Test
    fun `the rectangular rows are 35 and 25 at half the axial capacity, and 30 at three tenths`() {
        assertEquals(35.0, lambda(circular = false, braced = true, ratio = 0.50)!!.lambda, 1e-9)
        assertEquals(25.0, lambda(circular = false, braced = false, ratio = 0.50)!!.lambda, 1e-9)
        assertEquals(30.0, lambda(circular = false, braced = false, ratio = 0.30)!!.lambda, 1e-9)
        assertEquals(0.30, lambda(circular = false, braced = false, ratio = 0.30)!!.maxLoadRatio, 1e-9)
    }

    @Test
    fun `the circular rows are 28 and 20 at half the axial capacity, and 23 at three tenths`() {
        assertEquals(28.0, lambda(circular = true, braced = true, ratio = 0.50)!!.lambda, 1e-9)
        assertEquals(20.0, lambda(circular = true, braced = false, ratio = 0.50)!!.lambda, 1e-9)
        assertEquals(23.0, lambda(circular = true, braced = false, ratio = 0.30)!!.lambda, 1e-9)
    }

    @Test
    fun `a braced column keeps the state row, which is the higher of the two`() {
        assertEquals(35.0, lambda(circular = false, braced = true, ratio = 0.0)!!.lambda, 1e-9)
        assertEquals(28.0, lambda(circular = true, braced = true, ratio = 0.0)!!.lambda, 1e-9)
    }

    @Test
    fun `above half the axial capacity the table gives no row at all`() {
        assertNull(lambda(circular = false, braced = false, ratio = 0.51))
        assertNull(lambda(circular = true, braced = true, ratio = 0.51))
    }
}
