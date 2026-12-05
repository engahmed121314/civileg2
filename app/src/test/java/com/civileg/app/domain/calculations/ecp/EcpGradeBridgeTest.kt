package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.SteelGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The entity enum says WHICH grade; the ECP lookup decides the strength. Hand values: Table 1.1 t/cm2 x 98.0665. */
class EcpGradeBridgeTest {
    @Test
    fun `St 37 under ECP is 235_36 for a thin part, not the enum's 240`() {
        // 2.40 x 98.0665 = 235.36
        assertEquals(235.36, EcpGradeBridge.strength(SteelGrade.ST37, 10.7).fyMpa, 0.005)
        // the engine grade built from the same entity reads the same number
        assertEquals(235.36, EcpGradeBridge.engineGrade(SteelGrade.ST37).strength(10.7).fyMpa, 0.005)
        // the entity enum itself is untouched (ACI and SBC read it): 240
        assertEquals(240.0, SteelGrade.ST37.fy, 1e-9)
    }

    @Test
    fun `St 44 and St 52 take their own printed rows`() {
        assertEquals(2.80 * 98.0665, EcpGradeBridge.strength(SteelGrade.ST44, 12.0).fyMpa, 0.005) // 274.59
        assertEquals(3.35 * 98.0665, EcpGradeBridge.strength(SteelGrade.ST52, 60.0).fyMpa, 0.005) // 328.52
    }

    @Test
    fun `a grade ECP does not list keeps its own yield, with no nearest-Fy substitution`() {
        // A992 is 345 in the entity enum; the old map sent it to St 52 and read 360.
        val s = EcpGradeBridge.strength(SteelGrade.A992, 12.0)
        assertEquals(345.0, s.fyMpa, 1e-9)
        assertEquals(345.0, EcpGradeBridge.engineGrade(SteelGrade.A992).strength(12.0).fyMpa, 1e-9)
        assertTrue(s.basis, s.basis.contains("lists only St 37, 44 and 52"))
        // S275 stays 275 (the old map read 280 from St 44), S355 stays 355 (old: 360)
        assertEquals(275.0, EcpGradeBridge.strength(SteelGrade.S275, 12.0).fyMpa, 1e-9)
        assertEquals(355.0, EcpGradeBridge.strength(SteelGrade.S355, 12.0).fyMpa, 1e-9)
    }
}
