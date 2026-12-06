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

    @Test fun kMaxIsEq4WithTheBlockAt08c() {
        // fy 350: u = 0.8 x 0.45 = 0.36; K,max = (0.67/1.5) x 0.36 x (1 - 0.18)
        assertEquals((0.67 / 1.5) * 0.36 * 0.82, ECPBeam.kMax(350.0), 1e-12)
        // fy 360: u = 0.8 x 0.444 = 0.3552
        assertEquals((0.67 / 1.5) * 0.3552 * (1.0 - 0.3552 / 2.0), ECPBeam.kMax(360.0), 1e-12)
        // fy 240: u = 0.8 x 0.50 = 0.40
        assertEquals((0.67 / 1.5) * 0.40 * 0.80, ECPBeam.kMax(240.0), 1e-12)
    }

    @Test fun muMaxIsEq5OnTheSameRow() {
        // fcu 30, fy 350: (0.67 x 30 / 1.5) x 0.36 / (350 / 1.15)
        assertEquals(13.4 * 0.36 / (350.0 / 1.15), ECPBeam.muMax(30.0, 350.0), 1e-12)
        // fcu 25, fy 240: (0.67 x 25 / 1.5) x 0.40 / (240 / 1.15)
        assertEquals((0.67 * 25.0 / 1.5) * 0.40 / (240.0 / 1.15), ECPBeam.muMax(25.0, 240.0), 1e-12)
    }
}
