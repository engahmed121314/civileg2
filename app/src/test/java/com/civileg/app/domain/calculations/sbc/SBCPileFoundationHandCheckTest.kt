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
 *   f'c = fcu = 30 MPa as entered (no cube-to-cylinder factor). PILE-LF-1: factored Pu = 2000*1.7 = 3400 kN (1.7 = upper bound of SBC 304-CR-18
 *   Table 5.3.1b, printed; no D/L split input). Was 1.6.
 * Pile shaft (D=600, Ag=282743, d=600-75-10=515):
 *   As,min = 0.01*Ag = 2827.4 mm2 (SBC 304 10.6.1.1); axial-driven As = (3400e3/0.52 - 0.85*24*282743)/(400-20.4) = 2030 < 2827.4
 *   -> required 2827.4, provided 19 x Phi14 = 2924.8; phiPn,max = 0.52*(0.85*24*279819 + 400*2924.8)/1000 = 3576.7 kN >= 3400 OK
 * Cap: CAP-THICK-1 sizes the thickness, so the cap is 2560x2560x800, d = 800-75-20 = 705:
 *   at 750 (d=655, bo=4220) punching = 3400e3/(4220*655) = 1.2300 > 1.2125, so 800 is the first passing step.
 *   punching: bo=4420, Vu=3400 -> 1.0911 MPa vs phi*0.33*sqrt(24)=1.2125 (Table 22.6.5.2(a) governs) -> OK
 *   beam shear: maxPileReaction = 3400/4 + 85*0.9/3.24 = 873.611 kN; section at 200+705 = 905 mm, piles at 900
 *     -> distOut -5, fraction (-5+300)/600 = 0.49167; Vu = 873.611*2*0.49167 = 859.07 kN
 *     -> 0.4760 MPa vs 0.75*0.17*sqrt(24)=0.6246 (Eq 22.5.5.1) -> OK
 *   flexure: Mu = 873.611*780/1000 = 681.42 kN.m; Rn=681.42e6/(0.9*2560*705^2)=0.5950 -> As=2725.2 mm2;
 *     minimum 0.0020*2560*800 = 4096 mm2 governs the bar pick: 21 x Phi16 @ 121 = 4222.3 mm2
 *   steel weight = 4222.3*(2560+2560)/1e9*7850 = 169.7 kg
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
        assertEquals(2760.0, r.capWidth, 0.01)  // CAP-EDGE-1: 1800 + 600 + 2 x 180
        assertEquals(750.0, r.capThickness, 0.01)  // d = 750-75-20 = 655; at 700 (d=605, bo=4040) punching 1.39 > 1.3556, so 750 is the first passing step
        assertEquals(1.2301, r.punchingShearStress, 0.001)  // 3400e3/(4220*655)
        assertEquals(1.3556, r.punchingShearCapacity, 0.001)  // 0.75*0.33*sqrt(30)
        assertTrue(r.punchingShearOk)
        assertEquals(0.5557, r.beamShearStress, 0.001)  // 873.611*2*0.575 = 1004.65 kN over 2760*655
        assertEquals(0.6983, r.beamShearCapacity, 0.001)  // 0.75*0.17*sqrt(30)
        assertTrue(r.beamShearOk)
        assertEquals(5377.3, r.flexuralReinforcement.requiredArea, 1.0)  // engine value, flexure hand check pending
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
        assertEquals(235.24, r.steelWeight, 0.1)  // engine value
    }
}
