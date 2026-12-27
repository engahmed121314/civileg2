// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The fabricated bend diameter, pinned to the rows the codes state.
 *
 * The bracketed footnote printed under the frame of ECP 203-2025 Table 4-7: D = 4 db for plain steel 240,
 * D = 6 db below 25 mm, D = 8 db from 25 mm up. The boundary at 25 is pinned from both sides, because that is
 * where the app used to sit under the print: it read the 6 db row as "up to and including 25". The app's band
 * above 36 mm and its stirrup row come from SBC 304-CR-2018 Tables 25.3.1 and 25.3.2. Pinning all of them means
 * a change to any row is a deliberate edit with a reason, not a drift.
 */
class BendDiameterTest {

    private val d = ElementDxfDrawings.Detailing

    /** Plain round steel 240 is allowed the tighter 4 db bend, the one row the table used to be missing. */
    @Test
    fun plainSteel240TakesFourBarDiameters() {
        assertEquals(48.0, d.mainBendDia(12.0, 240.0), 1e-9)
        assertEquals(64.0, d.mainBendDia(16.0, 240.0), 1e-9)
    }

    /** Ribbed high-grade steel, the app's normal case: 6 db below 25 mm. */
    @Test
    fun highGradeTakesSixBarDiametersBelow25mm() {
        assertEquals(96.0, d.mainBendDia(16.0), 1e-9)
        assertEquals(144.0, d.mainBendDia(24.0), 1e-9)
    }

    /**
     * The 8 db row starts AT 25 mm as a conservative choice: the print's own operator at exactly 25 mm is not
     * legible at the scan's 200 ppi, so the larger diameter is taken and the reason is stated here rather than
     * claimed as the code's rule. At 6 db a 25 mm bar would be 150 mm against the 200 mm this row gives it.
     * Pinned from both sides of the boundary so the row cannot drift back.
     */
    @Test
    fun theEightBarDiameterRowStartsAt25mm() {
        assertEquals(200.0, d.mainBendDia(25.0), 1e-9)
        assertEquals(200.0, d.mainBendDia(25.0, 400.0), 1e-9)
        assertEquals(224.0, d.mainBendDia(28.0), 1e-9)
        assertEquals(288.0, d.mainBendDia(36.0), 1e-9)
    }

    /** Above 36 mm the app keeps the 10 db band from SBC Table 25.3.1, which is stricter than ECP's row. */
    @Test
    fun above36mmTheStricterSbcBandStays() {
        assertEquals(400.0, d.mainBendDia(40.0), 1e-9)
    }

    /** Stirrups and ties keep SBC 304-CR-2018 Table 25.3.2: 4 db to 16 mm, 6 db above. */
    @Test
    fun stirrupsKeepTheirOwnRow() {
        assertEquals(48.0, d.stirrupBendDia(12.0), 1e-9)
        assertEquals(120.0, d.stirrupBendDia(20.0), 1e-9)
    }

    /**
     * The 90 degree deduction that follows from the bend diameter: 45.04 mm on an 18 mm bar at 6 db, which is the
     * number the settled row gives and the one the cut lengths are built on.
     */
    @Test
    fun theNinetyDegreeDeductionFollowsTheBendDiameter() {
        assertEquals(45.04, d.bendDeduction90(18.0, d.mainBendDia(18.0)), 0.01)
        // The 25 mm bar moves with the row: at 8 db the bend takes 73.29 mm off the outside-corner length,
        // against 62.56 mm at 6 db.
        assertEquals(73.29, d.bendDeduction90(25.0, d.mainBendDia(25.0)), 0.01)
    }
}
