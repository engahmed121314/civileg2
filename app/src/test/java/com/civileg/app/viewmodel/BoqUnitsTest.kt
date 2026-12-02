package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class BoqUnitsTest {
    @Test
    fun steelStoredInKgIsPricedPerTon() {
        assertEquals(0.070458, steelKgToTons(70.458), 1e-9)
    }

    @Test
    fun beamFormworkUsesMmSectionAndMetreSpan() {
        // 250 x 600 mm, 5 m span: (2 x 0.6 + 0.25) x 5 = 7.25 m2
        assertEquals(7.25, beamFormworkM2(250.0, 600.0, 5.0), 1e-9)
        assertEquals(0.0, beamFormworkM2(0.0, 600.0, 5.0), 0.0)
    }
}
