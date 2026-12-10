package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

class HordiRibLoadsTest {

    @Test
    fun `loads and forces follow the panel geometry`() {
        val l = hordiRibLoads(deadKnM2 = 5.0, liveKnM2 = 3.0, ribSpacingMm = 500.0, spanM = 4.0, code = DesignCode.ECP)
        assertEquals(1.4 * 5.0 + 1.6 * 3.0, l.wuKnM2, 1e-9)   // 11.8
        assertEquals(5.9, l.wuRibKnM, 1e-9)
        assertEquals(11.8, l.momentKnM, 1e-9)                  // 5.9 * 16 / 8
        assertEquals(11.8, l.shearKn, 1e-9)                    // 5.9 * 4 / 2
    }

    @Test
    fun `own weight counts the topping plus the ribs and nothing in the voids`() {
        assertEquals(2.75, hordiOwnWeightKnM2(250.0, 50.0, 150.0, 500.0), 1e-9)
    }
}
