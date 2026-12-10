package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ECP2025FlexureLimitsTest {
    @Test fun `Table 4-1 c_max over d rows`() {
        assertEquals(0.50, ECP2025FlexureLimits.cMaxOverD(240.0), 1e-9)
        assertEquals(0.45, ECP2025FlexureLimits.cMaxOverD(350.0), 1e-9)
        assertEquals(0.41, ECP2025FlexureLimits.cMaxOverD(420.0), 1e-9)
        assertEquals(0.33, ECP2025FlexureLimits.cMaxOverD(700.0), 1e-9)
    }
    @Test fun `K max matches Rmax over gamma_c of Table 4-1`() {
        assertEquals(0.186 / 1.5, ECP2025FlexureLimits.kMax(420.0), 1e-12)
        assertEquals(0.214 / 1.5, ECP2025FlexureLimits.kMax(240.0), 1e-12)
        assertTrue("Table 4-1 caps K at fy 420 well below the old balanced 0.186", ECP2025FlexureLimits.kMax(420.0) < 0.15)
    }
    @Test fun `mu max reads the printed column times fcu`() {
        assertEquals(8.56e-4, ECP2025FlexureLimits.muMax(1.0, 240.0), 1e-12)
        assertEquals(4.08e-4, ECP2025FlexureLimits.muMax(1.0, 420.0), 1e-12)
        assertEquals(1.96e-4, ECP2025FlexureLimits.muMax(1.0, 700.0), 1e-12)
        assertEquals(0.0214, ECP2025FlexureLimits.muMax(25.0, 240.0), 1e-12)
    }

    /**
     * A grade between two printed rows used to take the next higher row, which hands the section the capacity of a
     * stronger steel than the one it is made of. There is no row for it now and no limit comes out: the call refuses
     * with a message that names the seven printed grades and the grade that was entered.
     */
    @Test fun `a grade the table does not print is refused, not stepped to a neighbour`() {
        for (fy in listOf(280.0, 360.0, 380.0, 450.0, 550.0, 800.0)) {
            try {
                ECP2025FlexureLimits.kMax(fy)
                fail("fy $fy is not a printed grade and must not return a limit")
            } catch (e: SteelGradeNotPrintedException) {
                val m = e.message ?: ""
                assertTrue("the refusal names the printed grades: $m", m.contains("240, 350, 400, 420, 500, 600 and 700"))
                assertTrue("the refusal names the grade that was entered: $m", m.contains("%.0f".format(fy)))
            }
        }
    }

    @Test fun `rowFor hands back the printed row or the refusal, never a neighbouring row`() {
        val printed = ECP2025FlexureLimits.rowFor(400.0)
        assertTrue(printed is ECP2025FlexureLimits.Grade.Printed)
        assertEquals(0.189, (printed as ECP2025FlexureLimits.Grade.Printed).rMax, 1e-9)
        assertTrue(ECP2025FlexureLimits.rowFor(360.0) is ECP2025FlexureLimits.Grade.NotPrinted)
        assertEquals(listOf(240.0, 350.0, 400.0, 420.0, 500.0, 600.0, 700.0), ECP2025FlexureLimits.PRINTED_GRADES)
    }
}
