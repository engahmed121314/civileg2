// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The waffle formwork arithmetic, by hand, in the one place the three pages call.
 *
 * 300 mm ribs at 600 mm c/c: two rib faces per metre in each direction, each 300 mm high, so 4 x 300/600 = 2.00 m2 of
 * rib side per m2 of plan, plus the 1.00 m2 of soffit under it = 3.00 m2 of formwork per m2 of plan. A 6.0 x 7.5 m
 * panel is 45.00 m2 of plan, so 45.00 x 3.00 = 135.00 m2.
 *
 * 400 mm ribs at 500 mm c/c: 4 x 400/500 = 3.20 m2 of rib side, plus 1.00 = 4.20 per m2; 45.00 m2 -> 189.00 m2.
 */
class WaffleFormworkTest {

    @Test
    fun `rib sides plus soffit per square metre of plan`() {
        assertEquals(3.0, WaffleFormwork.perM2(300.0, 600.0), 1e-9)
        assertEquals(4.2, WaffleFormwork.perM2(400.0, 500.0), 1e-9)
    }

    @Test
    fun `a panel is the plan area times that factor`() {
        assertEquals(135.0, WaffleFormwork.areaM2(6.0, 7.5, 300.0, 600.0), 1e-9)
        assertEquals(189.0, WaffleFormwork.areaM2(6.0, 7.5, 400.0, 500.0), 1e-9)
    }

    @Test
    fun `the note shows the formula, the numbers and what stays out`() {
        val note = WaffleFormwork.note(6.0, 7.5, 300.0, 600.0)
        assertTrue(note, note.contains("1 + 4 x 300/600 = 3.00 m2 per m2 of plan"))
        assertTrue(note, note.contains("6.00 x 7.50 = 45.00 m2 of plan"))
        assertTrue(note, note.contains("135.00 m2"))
        assertTrue("pans and edge forms stay said as excluded: $note", note.contains("Waffle pans and edge forms are not included"))
    }

    @Test
    fun `incomplete rib geometry forms no area and says so`() {
        // A spacing of zero would divide by zero; the caller gets a zero it can treat as "no area formed", and the
        // note says why rather than leaving a bare number.
        assertEquals(0.0, WaffleFormwork.perM2(300.0, 0.0), 1e-9)
        assertEquals(0.0, WaffleFormwork.areaM2(6.0, 7.5, 300.0, 0.0), 1e-9)
        val note = WaffleFormwork.note(6.0, 7.5, 300.0, 0.0)
        assertTrue(note, note.contains("the rib geometry is incomplete"))
    }
}
