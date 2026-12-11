package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The fabricated bend diameter, pinned to the rows the codes state.
 *
 * ECP 203-2025 clause 4-2-5-1 and the footnote to its Table 4-7: D = 4 db for plain steel 240, D = 6 db for
 * 6 < db <= 25, D = 8 db above 25. The app's band above 36 mm and its stirrup row come from SBC 304-CR-2018
 * Tables 25.3.1 and 25.3.2. Pinning all of them means a change to any row is a deliberate edit with a reason,
 * not a drift.
 */
class BendDiameterTest {

    private val d = ElementDxfDrawings.Detailing

    /** Plain round steel 240 is allowed the tighter 4 db bend, the one row the table used to be missing. */
    @Test
    fun plainSteel240TakesFourBarDiameters() {
        assertEquals(48.0, d.mainBendDia(12.0, 240.0), 1e-9)
        assertEquals(64.0, d.mainBendDia(16.0, 240.0), 1e-9)
    }

    /** Ribbed high-grade steel, the app's normal case: 6 db below 25 mm, and 8 db at 25 mm where the two rows meet. */
    @Test
    fun highGradeTakesSixBarDiametersBelow25mm() {
        assertEquals(96.0, d.mainBendDia(16.0), 1e-9)
        // ECP 203-2025 Table 4-7 prints two rows that both include 25 mm - 6 phi for 6 < phi <= 25 and 8 phi for
        // phi >= 25 - and both are minimums, so the greater governs: 25 mm bends at 8 phi, 200 mm.
        assertEquals(200.0, d.mainBendDia(25.0), 1e-9)
        assertEquals(200.0, d.mainBendDia(25.0, 400.0), 1e-9)
    }

    /** And 8 db above 25, up to the 36 mm band the app's own table adds. */
    @Test
    fun highGradeTakesEightBarDiametersAbove25mm() {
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
    }
}
