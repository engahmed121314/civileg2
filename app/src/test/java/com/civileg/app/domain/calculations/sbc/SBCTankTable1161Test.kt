package com.civileg.app.domain.calculations.sbc

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Table 11.6.1, read off printed page 88 (scan PDF page 107), for a cast-in-place wall with deformed bars.
 *
 * The print gives the row by bar size AND fy: a 16 mm or smaller bar at fy >= 420 takes 0.0012 longitudinal and 0.0020
 * transverse, and every other cast-in-place deformed row - a bar above 16 mm at any fy, or any bar below fy 420 - takes
 * 0.0015 and 0.0025. The table's heading also carries its condition: walls with in-plane Vu not above 0.5 phi Vc.
 */
class SBCTankTable1161Test {

    @Test
    fun `a 16 mm or smaller bar at fy 420 or above takes the light row`() {
        assertEquals(0.0012, SBCTank.table1161(420.0, 16.0).first, 1e-12)
        assertEquals(0.0020, SBCTank.table1161(420.0, 16.0).second, 1e-12)
        assertEquals(0.0012, SBCTank.table1161(500.0, 12.0).first, 1e-12)
        assertEquals(0.0020, SBCTank.table1161(500.0, 12.0).second, 1e-12)
    }

    @Test
    fun `a bar above 16 mm takes the heavy row at any fy`() {
        assertEquals(0.0015, SBCTank.table1161(420.0, 20.0).first, 1e-12)
        assertEquals(0.0025, SBCTank.table1161(420.0, 20.0).second, 1e-12)
        assertEquals(0.0015, SBCTank.table1161(500.0, 25.0).first, 1e-12)
        assertEquals(0.0025, SBCTank.table1161(500.0, 25.0).second, 1e-12)
    }

    @Test
    fun `below fy 420 every bar takes the heavy row`() {
        assertEquals(0.0015, SBCTank.table1161(280.0, 12.0).first, 1e-12)
        assertEquals(0.0025, SBCTank.table1161(280.0, 12.0).second, 1e-12)
        assertEquals(0.0015, SBCTank.table1161(400.0, 16.0).first, 1e-12)
        assertEquals(0.0025, SBCTank.table1161(400.0, 16.0).second, 1e-12)
    }
}
