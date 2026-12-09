package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class WaffleEnvelopeSelfWeightTest {

    @Test
    fun `the waffle envelope is the full solid depth at 25 kN per m3`() {
        // 250 mm topping + 50 mm rib: 0.30 m x 25 = 7.50 kN/m2, no credit for the voids.
        assertEquals(7.5, waffleEnvelopeSelfWeightKnM2(250.0, 50.0), 1e-9)
        assertEquals(25.0 * (250.0 + 50.0) / 1000.0, waffleEnvelopeSelfWeightKnM2(250.0, 50.0), 1e-12)
    }
}
