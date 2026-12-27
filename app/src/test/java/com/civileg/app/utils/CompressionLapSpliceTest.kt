// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Compression lap splice length, SBC 304-CR-2018 25.5.5.1(a).
 *
 * The clause has two rows. Up to 420 MPa the lap is 0.071 fy db. Above 420 it is the greater of (0.13 fy - 24) db
 * and 300 mm. The helper carried only the first row and its comment said so, so every grade above 420 was detailed
 * with a lap shorter than the clause asks for: at db 20 and fy 460 the sheet carried 653 mm where the clause asks
 * for 716, and at fy 500 it carried 710 mm where the clause asks for 820.
 *
 * The boundary belongs to the low row, and the two rows do not meet there: at 420 the low row gives 596.4 mm and
 * the high row would give 612 mm. So 420 is tested as its own case, and 419.9 and 420.1 sit either side of it. A
 * test that only checked above 420 would pass against an implementation that shifted the boundary.
 *
 * Every figure below is arithmetic on the clause, worked by hand, not read back out of the helper. The entry point
 * is Detailing.lsc, which is what the footing sheet, the footing card and the column sheet all print from, so one
 * number here governs all three.
 */
class CompressionLapSpliceTest {

    private val db = 20.0

    @Test
    fun `at 420 the clause keeps the low expression`() {
        // 0.071 x 420 x 20 = 596.4, not the 612.0 the high row would give at the same grade.
        assertEquals(596.4, ElementDxfDrawings.Detailing.lsc(db, 420.0), 1e-6)
    }

    @Test
    fun `below 420 the low expression governs`() {
        // 0.071 x 419.9 x 20 = 596.258
        assertEquals(596.258, ElementDxfDrawings.Detailing.lsc(db, 419.9), 1e-6)
    }

    @Test
    fun `just above 420 the high expression governs`() {
        // (0.13 x 420.1 - 24) x 20 = 30.613 x 20 = 612.26
        assertEquals(612.26, ElementDxfDrawings.Detailing.lsc(db, 420.1), 1e-6)
    }

    @Test
    fun `460 MPa gives the high expression, not the low one continued`() {
        // (0.13 x 460 - 24) x 20 = 35.8 x 20 = 716.0. The low row would have said 0.071 x 460 x 20 = 653.2.
        assertEquals(716.0, ElementDxfDrawings.Detailing.lsc(db, 460.0), 1e-6)
    }

    @Test
    fun `500 MPa gives the high expression`() {
        // (0.13 x 500 - 24) x 20 = 41.0 x 20 = 820.0. The low row would have said 710.0.
        assertEquals(820.0, ElementDxfDrawings.Detailing.lsc(db, 500.0), 1e-6)
    }

    @Test
    fun `the 300 mm floor applies on both rows`() {
        // Low row: 0.071 x 240 x 10 = 170.4, floored to 300.
        assertEquals(300.0, ElementDxfDrawings.Detailing.lsc(10.0, 240.0), 1e-6)
        // High row: (0.13 x 430 - 24) x 10 = 31.9 x 10 = 319, above the floor, so the expression governs.
        assertEquals(319.0, ElementDxfDrawings.Detailing.lsc(10.0, 430.0), 1e-6)
        // High row below the floor: (0.13 x 421 - 24) x 10 = 30.73 x 10 = 307.3, still above 300.
        assertEquals(307.3, ElementDxfDrawings.Detailing.lsc(10.0, 421.0), 1e-6)
    }
}
