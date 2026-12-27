// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.FootingCover
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Table 4-13 in the group a footing reads, all elements other than walls and solid slabs, carries four exposure
 * classes of the tension surface. Class 4 is 40 mm at fcu above 25 N/mm2 and 45 mm at fcu at or below it, so a
 * footing whose engineer types class 4 reads the table's cover instead of being refused as if the table stopped
 * at the third class.
 */
class FootingCoverTable413Test {

    @Test
    fun `the four classes of the general group at fcu above 25`() {
        assertEquals(20.0, FootingCover.tableMm(1, 30.0), 0.0)
        assertEquals(25.0, FootingCover.tableMm(2, 30.0), 0.0)
        assertEquals(30.0, FootingCover.tableMm(3, 30.0), 0.0)
        assertEquals(40.0, FootingCover.tableMm(4, 30.0), 0.0)
    }

    @Test
    fun `the four classes of the general group at fcu at or below 25`() {
        assertEquals(25.0, FootingCover.tableMm(1, 25.0), 0.0)
        assertEquals(30.0, FootingCover.tableMm(2, 25.0), 0.0)
        assertEquals(35.0, FootingCover.tableMm(3, 25.0), 0.0)
        assertEquals(45.0, FootingCover.tableMm(4, 25.0), 0.0)
    }

    @Test
    fun `class four is floored at the largest bar diameter like every other class`() {
        assertEquals(40.0, FootingCover.tableCoverMm(4, 30.0, 20.0), 0.0)
        assertEquals(50.0, FootingCover.tableCoverMm(4, 25.0, 50.0), 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a class the table does not carry is refused`() {
        FootingCover.tableMm(5, 30.0)
    }
}
