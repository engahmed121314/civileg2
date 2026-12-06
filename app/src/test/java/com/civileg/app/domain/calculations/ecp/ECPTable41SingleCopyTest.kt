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

    @Test fun kMaxIsTheLowerOfTheDerivedValueAndThePrintedColumn() {
        // fy 350: derived (0.67/1.5) x 0.36 x 0.82 = 0.13187, printed 0.196/1.5 = 0.13067 -> printed governs
        assertEquals(0.196 / 1.5, ECPBeam.kMax(350.0), 1e-12)
        // fy 400: derived (0.67/1.5) x 0.336 x 0.832 = 0.12487, printed 0.189/1.5 = 0.12600 -> derived governs
        assertEquals((0.67 / 1.5) * 0.336 * (1.0 - 0.336 / 2.0), ECPBeam.kMax(400.0), 1e-12)
        // fy 240: derived 0.14293, printed 0.214/1.5 = 0.14267 -> printed governs
        assertEquals(0.214 / 1.5, ECPBeam.kMax(240.0), 1e-12)
        // fy 360: printed column interpolated 0.1946/1.5 = 0.12973, derived 0.13048 -> printed governs
        assertEquals(0.1946 / 1.5, ECPBeam.kMax(360.0), 1e-12)
    }

    @Test fun muMaxIsEq5OnTheSameRow() {
        // fcu 30, fy 350: derived 13.4 x 0.36 / (350/1.15) = 0.015850, printed 5.23e-4 x 30 = 0.015690 -> printed governs
        assertEquals(5.23e-4 * 30.0, ECPBeam.muMax(30.0, 350.0), 1e-12)
        // fcu 25, fy 420: printed 4.08e-4 x 25 = 0.010200, derived 0.010029 -> derived governs
        assertEquals((0.67 * 25.0 / 1.5) * 0.328 / (420.0 / 1.15), ECPBeam.muMax(25.0, 420.0), 1e-12)
    }
}
