package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ECP2025FlexureLimitsTest {
    @Test fun `Table 4-1 c_max over d is read off the printed rows`() {
        assertEquals(0.50, ECP2025FlexureLimits.printedRowOrThrow(240.0).cMaxOverD, 1e-9)
        assertEquals(0.41, ECP2025FlexureLimits.printedRowOrThrow(420.0).cMaxOverD, 1e-9)
        assertEquals(0.45, ECP2025FlexureLimits.printedRowOrThrow(350.0).cMaxOverD, 1e-9)
    }
    @Test fun `a grade between printed rows has no row and is refused`() {
        // 360 and 280 sit between printed rows. Neither is stepped to a neighbour: the table prints seven grades and
        // the limits are read off a printed row only.
        for (unprinted in listOf(360.0, 280.0, 450.0)) {
            assertNull("no printed row for $unprinted", ECP2025FlexureLimits.printedRowOrNull(unprinted))
            assertTrue(ECP2025FlexureLimits.rowFor(unprinted) is ECP2025FlexureLimits.Grade.NotPrinted)
            assertTrue(ECP2025FlexureLimits.refusalMessage(unprinted).isNotEmpty())
        }
        assertEquals("", ECP2025FlexureLimits.refusalMessage(420.0))
    }
    @Test fun `K max matches Rmax over gamma_c of Table 4-1`() {
        assertEquals(0.186 / 1.5, ECP2025FlexureLimits.kMax(ECP2025FlexureLimits.printedRowOrThrow(420.0)), 1e-12)
        assertEquals(0.214 / 1.5, ECP2025FlexureLimits.kMax(ECP2025FlexureLimits.printedRowOrThrow(240.0)), 1e-12)
    }
    @Test fun `mu max reads the printed column times fcu`() {
        assertEquals(8.56e-4, ECP2025FlexureLimits.muMax(1.0, ECP2025FlexureLimits.printedRowOrThrow(240.0)), 1e-12)
        assertEquals(4.08e-4, ECP2025FlexureLimits.muMax(1.0, ECP2025FlexureLimits.printedRowOrThrow(420.0)), 1e-12)
        assertEquals(1.96e-4, ECP2025FlexureLimits.muMax(1.0, ECP2025FlexureLimits.printedRowOrThrow(700.0)), 1e-12)
        assertEquals(0.0214, ECP2025FlexureLimits.muMax(25.0, ECP2025FlexureLimits.printedRowOrThrow(240.0)), 1e-12)
    }
    @Test fun `Table 4-2 rows are read off the printed row of the same grade`() {
        val g = ECP2025FlexureLimits.printedRowOrThrow(420.0)
        assertEquals(3.03e-4 * 25.0, ECP2025FlexureLimits.muMaxRedistributed(25.0, g), 1e-12)
        assertEquals(0.146, ECP2025FlexureLimits.rMaxRedistributed(g), 1e-12)
        assertTrue(ECP2025FlexureLimits.rMaxRedistributed(g) < g.rMax)
    }
}
