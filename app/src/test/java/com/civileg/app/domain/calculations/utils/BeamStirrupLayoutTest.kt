package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/** Hand counts: zone = span / 4 unless given; count = 2 ceil(zone / sSup) + ceil((span - 2 zone) / sMid). */
class BeamStirrupLayoutTest {
    @Test
    fun uniform200On6m_is31() {
        // zone 1500: 2 x ceil(7.5) = 16, middle 3000: ceil(15) = 15
        assertEquals(31, BeamStirrupLayout.count(6000.0, 0.0, 200.0, 200.0))
    }

    @Test
    fun uniform150On6m_is40() {
        // zone 1500: 2 x ceil(10) = 20, middle ceil(20) = 20
        assertEquals(40, BeamStirrupLayout.count(6000.0, 0.0, 150.0, 150.0))
    }

    @Test
    fun zonedSpacing_is45() {
        // 2 x ceil(1500 / 100) = 30, middle ceil(3000 / 200) = 15
        assertEquals(45, BeamStirrupLayout.count(6000.0, 0.0, 100.0, 200.0))
    }

    @Test
    fun givenZoneIsCappedAtHalfSpan() {
        assertEquals(3000.0, BeamStirrupLayout.zoneMm(6000.0, 5000.0), 1e-9)
    }
}
