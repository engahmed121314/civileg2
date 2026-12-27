// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.pileConcreteWorkingUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-CONC-1: the design reference printed: Qall = A x Fco, Fco = 4.0 to 5.0 N/mm2 (4.0 used).
 * D 600: A = pi*600^2/4 = 282743.3 mm2, capacity = 1130.973 kN. Demand 945.321 kN -> 0.8359.
 * D 300: A = 70685.8 mm2, capacity = 282.743 kN. Demand 500 kN -> 1.7684 (fails).
 */
class PileConcreteWorkingStressHandCheckTest {
    @Test fun defaultPilePasses() {
        assertEquals(0.83585, pileConcreteWorkingUtil(600.0, 945.321), 1e-4)
    }
    @Test fun slenderPileFails() {
        val u = pileConcreteWorkingUtil(300.0, 500.0)
        assertEquals(1.7684, u, 1e-3)
        assertTrue(u > 1.0)
    }
    @Test fun zeroDiameterSafeGuard() {
        assertEquals(0.0, pileConcreteWorkingUtil(0.0, 100.0), 0.0)
    }
}
