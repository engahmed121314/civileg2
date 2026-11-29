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
 * Cap: CAP-THICK-1 sizes the thickness, so the cap is 2560x2560x750, d = 750-75-20 = 655:
 *   at 700 mm (d=605, bo=4020) punching = 3200e3/(4020*605) = 1.3157 > 1.2125, so 750 is the first passing step.
 *   punching: bo=4220, Vu=3200 -> 1.1577 MPa vs phi*0.33*sqrt(24)=1.2125 (Table 22.6.5.2(a) governs, p.178) -> OK
 *   beam shear: maxPileReaction = 3200/4 + 80*0.9/3.24 = 822.222 kN; section at 200+655 = 855 mm, piles at 900
 *     -> distOut 45, fraction (45+300)/600 = 0.575; Vu = 822.222*2*0.575 = 945.556 kN
 *     -> 0.5639 MPa vs 0.75*0.17*sqrt(24)=0.6246 (Eq 22.5.5.1, p.173) -> OK
 *   flexure: Mu = 822.222*780/1000 = 641.33 kN.m; Rn=641.33e6/(0.9*2560*655^2)=0.64878 -> As=2764.5 mm2;
 *     minimum 0.0020*2560*750 = 3840 mm2 governs the bar pick: 25 x Phi14 @ 102 = 3848.5 mm2
 *   steel weight = 3848.5*(2560+2560)/1e9*7850 = 154.7 kg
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
        assertEquals(750.0, r.capThickness, 0.01)
        assertEquals(1.1577, r.punchingShearStress, 0.001)
        assertEquals(1.2125, r.punchingShearCapacity, 0.001)
        assertTrue(r.punchingShearOk)
        assertEquals(0.5639, r.beamShearStress, 0.001)
        assertEquals(0.6246, r.beamShearCapacity, 0.001)
        assertTrue(r.beamShearOk)
        assertEquals(2764.5, r.flexuralReinforcement.requiredArea, 1.0)
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
        assertEquals(154.7, r.steelWeight, 0.1)
    }
}
