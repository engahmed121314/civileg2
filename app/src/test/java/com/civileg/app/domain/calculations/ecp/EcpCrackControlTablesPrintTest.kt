package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Tables 4-14 and 4-15, read off printed page 4-74, for the sections 3 and 4 column - the one a water-retaining element
 * falls in.
 *
 * Table 4-14 (fy 240): 140 N/mm2 up to a 16 mm bar, 120 up to 20, 100 up to 32.
 * Table 4-15 (fy 350 and 420): 220 up to 10 mm, 200 up to 12, 180 up to 18, 160 up to 22, 140 up to 25, 120 up to 32.
 * The tables are steps on a maximum bar diameter, so a bar takes the first row that covers it, and a bar above the last
 * row has no row at all.
 */
class EcpCrackControlTablesPrintTest {

    @Test
    fun `the fy 240 table is the printed one`() {
        assertEquals(140.0, ECPTank.allowableServiceStress(16.0, 240.0)!!, 1e-9)
        assertEquals(120.0, ECPTank.allowableServiceStress(20.0, 240.0)!!, 1e-9)
        assertEquals(100.0, ECPTank.allowableServiceStress(32.0, 240.0)!!, 1e-9)
    }

    @Test
    fun `the fy 350 and 420 table is the printed one`() {
        val printed = listOf(
            10.0 to 220.0, 12.0 to 200.0, 18.0 to 180.0, 22.0 to 160.0, 25.0 to 140.0, 32.0 to 120.0
        )
        for ((dia, stress) in printed) {
            assertEquals("fy 350 at ${dia} mm", stress, ECPTank.allowableServiceStress(dia, 350.0)!!, 1e-9)
            assertEquals("fy 420 at ${dia} mm", stress, ECPTank.allowableServiceStress(dia, 420.0)!!, 1e-9)
        }
    }

    @Test
    fun `the minimum-steel thickness band is the print's own linear relation`() {
        // Printed page 4-76 draws the minimum-steel curve against thickness and says of the columns between 200 and
        // 600 mm that the ratio is taken from the linear relation, for the smoothed curve, per face and per direction.
        // The tank's 0.15% below 200 and 0.30% above 600 with the line between is that curve: the code's interpolation
        // here is the code's, not the app's.
        assertEquals(0.0015, ECPTank.rhoMinSection3(200.0), 1e-12)
        assertEquals(0.0030, ECPTank.rhoMinSection3(600.0), 1e-12)
        assertEquals(0.00225, ECPTank.rhoMinSection3(400.0), 1e-12)
        assertEquals(0.0015, ECPTank.rhoMinSection3(150.0), 1e-12)
        assertEquals(0.0030, ECPTank.rhoMinSection3(800.0), 1e-12)
    }

    @Test
    fun `a bar between printed diameters takes the row that covers it, and one above the last has no row`() {
        // 14 mm is not a row of Table 4-15: the 18 mm row covers it.
        assertEquals(180.0, ECPTank.allowableServiceStress(14.0, 350.0)!!, 1e-9)
        assertNull("above the last printed diameter", ECPTank.allowableServiceStress(40.0, 350.0))
        assertNull("a grade with no printed table", ECPTank.allowableServiceStress(16.0, 400.0))
    }
}
