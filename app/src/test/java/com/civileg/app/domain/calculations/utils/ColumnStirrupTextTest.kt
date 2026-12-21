package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The column report's stirrup line comes from the ties the design placed.
 *
 * The two cases are the artifact run's own: a column with 10 mm ties at 180 mm, whose report printed "5Ø8/m'" while its
 * drawing printed "17Ø10 @ 180"; and the 8 mm at 200 mm case, which must print exactly what it printed before so this
 * change moves nothing that was already right.
 */
class ColumnStirrupTextTest {

    @Test
    fun `a column with 10 mm ties at 180 no longer states 8 mm at 200`() {
        assertEquals("6Φ10/m'", columnStirrupText(diameterMm = 10, spacingMm = 180.0))
    }

    @Test
    fun `a column whose ties are 8 at 200 prints what it always printed`() {
        // The declaration's default, character for character - so the case that was right does not move.
        assertEquals("5Φ8/m'", columnStirrupText(diameterMm = 8, spacingMm = 200.0))
    }

    @Test
    fun `the line follows both the diameter and the pitch`() {
        assertEquals("4Φ12/m'", columnStirrupText(diameterMm = 12, spacingMm = 250.0))
        assertEquals("10Φ8/m'", columnStirrupText(diameterMm = 8, spacingMm = 100.0))
    }

    @Test
    fun `a design with no ties says so rather than naming a bar`() {
        assertEquals("not stated", columnStirrupText(diameterMm = 0, spacingMm = 0.0))
    }
}
