// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SbcSlendernessTest {

    @Test
    fun `single curvature at the extreme gives 22, the clause at M1 over M2 equal minus one`() {
        // Same sense at both ends is single curvature, which is the negative end of the ratio.
        val r = SbcSlenderness.ratio(100.0, 100.0)
        assertEquals(-1.0, r, 1e-9)
        assertEquals(22.0, SbcSlenderness.BASE + SbcSlenderness.FACTOR * r, 1e-9)
    }

    @Test
    fun `double curvature gives a positive ratio and a higher limit`() {
        val r = SbcSlenderness.ratio(-50.0, 100.0)
        assertEquals(0.5, r, 1e-9)
        // Equal opposite moments are the double-curvature extreme: 34 + 12(1) = 46, so the 40 cap binds.
        val d = SbcSlenderness.decide(true, listOf(SbcEndMoments("COMB1", -100.0, 100.0)))!!
        assertEquals(40.0, d.limit, 1e-9)
        assertTrue(d.criterion.contains("capped at 40 by 6.2.5(c)"))
    }

    @Test
    fun `the ratio never leaves minus one to one`() {
        assertEquals(-1.0, SbcSlenderness.ratio(100.0, 100.0), 1e-9)
        assertEquals(-0.3333333333333333, SbcSlenderness.ratio(300.0, 100.0), 1e-9)
        assertEquals(1.0, SbcSlenderness.ratio(-100.0, 100.0), 1e-9)
        assertEquals(0.0, SbcSlenderness.ratio(0.0, 0.0), 1e-9)
    }

    @Test
    fun `double curvature of equal ends sits at the cap`() {
        val d = SbcSlenderness.decide(true, listOf(SbcEndMoments("COMB1", -100.0, 100.0)))!!
        assertEquals(40.0, d.limit, 1e-9)
        assertEquals(1.0, d.ratio, 1e-9)
    }

    @Test
    fun `a sway frame takes 22 and no ratio enters`() {
        val d = SbcSlenderness.decide(false, listOf(SbcEndMoments("COMB1", 100.0, 100.0)))!!
        assertEquals(22.0, d.limit, 1e-9)
        assertEquals("", d.combination)
        assertTrue(d.criterion.contains("6.2.5(a)"))
        assertTrue(d.criterion.contains("not braced against sidesway"))
    }

    @Test
    fun `a braced frame governs on the smallest limit over the combinations`() {
        val d = SbcSlenderness.decide(
            true,
            listOf(
                SbcEndMoments("COMB1", 90.0, 100.0),   // double-ish: 34 + 12(0.9) = 44.8 -> 40
                SbcEndMoments("COMB2", -100.0, 100.0), // single curvature: 22
                SbcEndMoments("COMB3", -20.0, 100.0)   // 34 + 12(-0.2) = 31.6
            )
        )!!
        // COMB1 is single curvature (same sense), so it carries the lowest limit of the three.
        assertEquals(23.2, d.limit, 1e-9)
        assertEquals("COMB1", d.combination)
    }

    @Test
    fun `a braced frame with no end moments refuses rather than taking 22`() {
        assertNull(SbcSlenderness.decide(true, emptyList()))
    }

    @Test
    fun `the criterion line carries the arithmetic that produced the limit`() {
        val d = SbcSlenderness.decide(true, listOf(SbcEndMoments("COMB1", -40.0, 100.0)))!!
        assertEquals(38.8, d.limit, 1e-9)
        assertTrue(d.criterion.contains("6.2.5(b)"))
        assertTrue(d.criterion.contains("34 + 12(M1/M2) = 38.8"))
    }
}
