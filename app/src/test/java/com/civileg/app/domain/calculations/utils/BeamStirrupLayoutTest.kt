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

    @Test
    fun ecpStirrupCut_phi10_fy400_clear520_is2290() {
        // D = 6 phi = 60, rc = 35: perimeter 2 x 510 x 2 = 2040, corners 4 x (70 - 54.98) = 60.1, hooks 2 x (54.98 + 100) = 310.0 -> 2289.9 -> 2290
        assertEquals(2290.0, BeamStirrupLayout.ecpStirrupCutMm(520.0, 520.0, 10.0, 400.0), 1e-9)
    }

    @Test
    fun ecpStirrupCut_phi10_fy400_clear500_is2210() {
        assertEquals(2210.0, BeamStirrupLayout.ecpStirrupCutMm(500.0, 500.0, 10.0, 400.0), 1e-9)
    }

    @Test
    fun ecpBendDiameter_followsTable47Footnote() {
        assertEquals(40.0, BeamStirrupLayout.ecpBendDiaMm(10.0, 240.0), 1e-9)   // 4 phi, steel 240
        assertEquals(60.0, BeamStirrupLayout.ecpBendDiaMm(10.0, 400.0), 1e-9)   // 6 phi
        assertEquals(224.0, BeamStirrupLayout.ecpBendDiaMm(28.0, 400.0), 1e-9)  // 8 phi above 25
        assertEquals(100.0, BeamStirrupLayout.ecpHookExtensionMm(10.0), 1e-9)
    }
}
