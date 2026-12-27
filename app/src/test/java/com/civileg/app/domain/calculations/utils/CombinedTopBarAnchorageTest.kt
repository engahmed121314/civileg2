// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The top mat's anchorage is ECP 203's own: Eq [4-66] with the Table 4-7 hook coefficient of 0.75, and the ECP minimum
 * for a ribbed bar, which the hook does not reduce. The coefficient and the minimum are pinned separately because the
 * required length is the greater of the two, and a test at one case would only ever prove whichever governs there.
 */
class CombinedTopBarAnchorageTest {

    private val fcu = 30.0
    private val fy = 360.0
    private val db = 16.0

    @Test
    fun `the hook coefficient shortens the formula length to three quarters of the straight one`() {
        val hooked = RcDevelopmentLength.ecpTension(fcu, fy, db, endShapeAlpha = 0.75)
        val straight = RcDevelopmentLength.ecpTension(fcu, fy, db, endShapeAlpha = 1.0)
        assertEquals(0.75, hooked.formulaLength / straight.formulaLength, 1e-9)
    }

    @Test
    fun `the ECP minimum is not reduced by the hook`() {
        val a = CombinedTopBar.anchorage(availableMm = 1000.0, fcuMpa = fcu, fyMpa = fy, barDiaMm = db)
        assertEquals(40.0 * db, a.minimumMm, 1e-9)
        assertTrue("the required length can never fall below the minimum", a.requiredMm >= a.minimumMm - 1e-9)
    }

    @Test
    fun `a short projection is reported short and a long one satisfied`() {
        assertFalse(CombinedTopBar.anchorage(200.0, fcu, fy, db).satisfied)
        val long = CombinedTopBar.anchorage(1500.0, fcu, fy, db)
        assertTrue(long.satisfied)
        assertEquals(1500.0, long.availableMm, 1e-9)
    }

    @Test
    fun `the line states the basis, both numbers and the verdict`() {
        val line = CombinedTopBar.anchorage(200.0, fcu, fy, db).line()
        assertTrue(line, line.contains("SHORT"))
        assertTrue(line, line.contains("ECP 203 Table 4-7"))
        assertTrue(line, line.contains("0.75"))
        assertTrue(line, line.contains("200.0 mm available"))
    }

    @Test
    fun `a top bar is counted as cast over 300 mm of concrete and a lower bar is not`() {
        val top = CombinedTopBar.anchorage(1000.0, fcu, fy, db)
        val lower = CombinedTopBar.anchorage(1000.0, fcu, fy, db, topBarWithMoreThan300mmBelow = false)
        assertTrue("a top bar must need more than the same bar lower down", top.formulaMm > lower.formulaMm)
    }
}
