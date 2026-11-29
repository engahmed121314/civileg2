package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileCapInput
import com.civileg.app.domain.PileInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Hand check of the SBC 304 pile structural design.
 * Case: 4 piles D600 @1800, column 400x400, P=2000 kN service, M=50 kN.m, fcu=30, fy=400, cover=75.
 *   f'c = 0.8*30 = 24 MPa. Factored: Pu = 2000*1.6 = 3200 kN (max(1.4,1.6), no D/L split).
 * Pile shaft (D=600, Ag=282743, d=600-75-10=515):
 *   As,min = 0.01*Ag = 2827.4 mm2 (SBC 304 10.6.1.1, p.78); axial-driven As = (3200e3/0.52 - 0.85*24*282743)/(400-20.4) = 1016
 *   -> required 2827.4, provided 19 x Phi14 = 2924.8; phiPn,max = 0.52*(0.85*24*279819 + 400*2924.8)/1000 = 3576 kN >= 3200 OK
 * Cap (2560x2560x450, d=355):
 *   punching: bo=3020, Vu=3200 -> 2.985 MPa vs phi*0.33*sqrt(24)=1.2125 (Table 22.6.5.2(a) governs, p.178) -> fails, studs provided
 *   beam shear: Vu=1600 -> 1.7606 MPa vs 0.75*0.17*sqrt(24)=0.6246 (Eq 22.5.5.1, p.173) -> fails
 *   flexure: Mu = 800 kN * 780 mm / 1000 = 624 kN.m; Rn=624e6/(0.9*2560*355^2)=2.149 -> rho=0.005693 -> As=5171 mm2
 *     (before the unit fix the engine computed ~2e6 mm2)
 *   steel weight = 2*5343.8*2560/1e9*7850 = 214.8 kg (was 214780 kg: mm-vs-m slip)
 */
class SBCPileFoundationHandCheckTest {
    private val input = PileInput(
        axialLoad = 2000.0, numberOfPiles = 4, pileDiameter = 600.0, spacing = 1800.0,
        columnWidth = 400.0, columnLength = 400.0, capConcreteCover = 75.0, fcu = 30.0, fy = 400.0, momentLoad = 50.0
    )

    @Test fun pileShaftReinforcement() {
        val r = SBCPileFoundation().designPileReinforcement(input, 2000.0, 50.0)
        assertEquals(2827.43, r.requiredLongitudinalArea, 0.1)
        assertEquals(19, r.longitudinalBars)
        assertEquals(14, r.longitudinalDiameter)
        assertTrue(r.isSafe)
    }

    @Test fun capChecksHandValues() {
        val r = SBCPileFoundation().designPileCap(
            PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
                pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
        )
        assertEquals(2560.0, r.capWidth, 0.01)
        assertEquals(2.9848, r.punchingShearStress, 0.001)
        assertEquals(1.2125, r.punchingShearCapacity, 0.001)
        assertFalse(r.punchingShearOk)
        assertEquals(1.7606, r.beamShearStress, 0.001)
        assertEquals(0.6246, r.beamShearCapacity, 0.001)
        assertEquals(5171.1, r.flexuralReinforcement.requiredArea, 1.0)
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
        assertEquals(214.8, r.steelWeight, 0.1)
    }
}
