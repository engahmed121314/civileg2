package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Table 4-1 is one table. The beam used to carry its own copy of the seven c_max/d rows beside the copy in
 * ECP2025FlexureLimits; both are the code's printed column, so the beam now reads the shared one and the two
 * cannot drift. Every expected value below is the printed row, and the two limits are hand arithmetic from
 * Eq 4-4 and Eq 4-5 with gamma_c = 1.5 and gamma_s = 1.15.
 */
class ECPTable41SingleCopyTest {

    private val rows = listOf(240.0 to 0.50, 350.0 to 0.45, 400.0 to 0.42, 420.0 to 0.41, 500.0 to 0.39, 600.0 to 0.36, 700.0 to 0.33)

    @Test fun tableRowsAreThePrintedColumn() {
        for ((fy, c) in rows) {
            assertEquals("c_max/d at fy $fy", c, ECP2025FlexureLimits.cMaxOverD(fy), 1e-12)
        }
        // fy 360 sits between the 350 and 400 rows: 0.45 - 0.03 x 10/50
        assertEquals(0.444, ECP2025FlexureLimits.cMaxOverD(360.0), 1e-12)
    }

    @Test fun beamReadsTheSameTableAsTheSharedCopy() {
        for (fy in listOf(240.0, 350.0, 360.0, 400.0, 420.0, 500.0, 550.0, 600.0, 700.0)) {
            assertEquals("fy $fy", ECP2025FlexureLimits.cMaxOverD(fy), ECPBeam.cMaxOverD(fy), 0.0)
        }
    }

    @Test fun kMaxIsThePrintedColumnOverGammaC() {
        // Eq 4-4 names the tabulated Rmax, so every row is the printed column over gamma_c = 1.5 and nothing
        // below it. The derived block value from c_max/d is a different number, not the column rounded: it is
        // 0.90% under the column at fy 400 (0.12487 against 0.12600) and 1.23% under at fy 420 (0.12248 against
        // 0.12400), and this test used to assert the derived value at fy 400 as the rule.
        val printed = mapOf(240.0 to 0.214, 350.0 to 0.196, 400.0 to 0.189, 420.0 to 0.186, 500.0 to 0.176, 600.0 to 0.165, 700.0 to 0.155)
        for ((fy, r) in printed) assertEquals("fy $fy", r / 1.5, ECPBeam.kMax(fy), 1e-12)
        // fy 360 sits between the 350 and 400 rows: 0.196 - 0.007 x 10/50 = 0.1946
        assertEquals(0.1946 / 1.5, ECPBeam.kMax(360.0), 1e-12)
    }

    @Test fun muMaxIsEq5OnTheSameRow() {
        // Eq 4-5 names the tabulated mu_max coefficient, so the printed column governs on every row.
        // fcu 30, fy 350: 5.23e-4 x 30 = 0.015690
        assertEquals(5.23e-4 * 30.0, ECPBeam.muMax(30.0, 350.0), 1e-12)
        // fcu 25, fy 420: 4.08e-4 x 25 = 0.010200, against the derived 0.010029 this assertion used to pin
        assertEquals(4.08e-4 * 25.0, ECPBeam.muMax(25.0, 420.0), 1e-12)
        // fcu 25, fy 400: 4.36e-4 x 25 = 0.010900, against the derived 0.010787
        assertEquals(4.36e-4 * 25.0, ECPBeam.muMax(25.0, 400.0), 1e-12)
    }
}
