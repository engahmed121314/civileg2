// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStrapFooting
import com.civileg.app.domain.calculations.ecp.ECPStrapFooting
import com.civileg.app.domain.calculations.sbc.SBCStrapFooting
import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The strap beam's stirrup term is fy·Av·d/s times the factor of the code being designed to, and that factor is an
 * input. ECP 203-2025 divides the stirrup steel by gamma_s = 1.15; ACI 318M-14 11.4.7.2 gives Vs = Av·fyt·d/s and
 * 9.3.2.3 reduces it by phi = 0.75, and SBC 304-CR-18 takes the same phi. The engine multiplied by 0.87 - ECP's
 * number - on all three lanes, so on ACI and SBC the stirrup term was 16% larger than phi·Vs while the concrete term
 * beside it already carried phi: the sum added a factored Vc to an unfactored Vs.
 *
 * A capacity that reads high does two things the user sees. It passes a section the code fails, and it issues stirrup
 * spacing wider than the code allows. Both are pinned here, and both fail on the old constant.
 *
 * Hand values on the documented per-code input set (P1 500, P2 300 kN, 4.0 m c-c, columns 300x500, soil 150 kPa,
 * fcu 25, fy 360, strap beam 400 wide, cover 75): R1 = 500·4.0/3.5 = 571.43 kN, Ms = 571.43·0.5·1.6 = 457.14 kN.m,
 * V = |500 − 571.43|·1.6 = 114.29 kN, the depth is the 600 mm minimum, d = 525, Av = 2·π/4·8² = 100.53 mm², and
 * fy·Av·d/(200·1000) = 95.00 kN.
 *  ACI: Vc = 0.75·0.17·√20·400·525/1000 = 119.74 kN, above V, so the spacing is the 200 mm maximum and
 *   Vn = 119.74 + 0.75·95.00 = 190.99 kN. On 0.87 the same line gave 202.39.
 *  SBC: V = 121.43 kN (Table 5.3.1b, 1.4D + 1.7L), Vc = 119.74, sReq = 8.4 m, so 200 mm again and Vn = 190.99.
 *  ECP: Vc = 0.12·√(25/1.5)·400·525/1000 = 102.88 kN, sReq = 1448 mm, so 200 mm, and
 *   Vn = 102.88 + (360/1.15)·100.53·525/(200·1000) = 185.49 kN - unchanged, because 1/1.15 is what it already had.
 */
class StrapFootingStirrupSteelFactorTest {

    private val inputs = StrapFootingDesignEngine.Inputs(
        column1Load = 500.0, column2Load = 300.0, distanceBetweenColumns = 4000.0,
        column1Width = 300.0, column1Depth = 500.0, column2Width = 300.0, column2Depth = 500.0,
        soilBearingCapacity = 150.0, fcu = 25.0, fy = 360.0, strapBeamWidth = 400.0
    )

    /** The same section with the load and the strap depth given, so the depth the check runs on is fixed. */
    private fun atLoad(p1: Double, depth: Double) = StrapFootingDesignEngine.Inputs(
        column1Load = p1, column2Load = 300.0, distanceBetweenColumns = 4000.0,
        column1Width = 300.0, column1Depth = 500.0, column2Width = 300.0, column2Depth = 500.0,
        soilBearingCapacity = 150.0, fcu = 25.0, fy = 360.0, strapBeamWidth = 400.0,
        strapBeamDepth = depth
    )

    @Test
    fun theAciStirrupTermCarriesTheShearPhi() {
        val r = ACIStrapFooting().design(inputs)
        assertEquals(114.29, r.strapShear, 0.01)
        assertEquals(200.0, r.strapBeam.stirrupSpacing, 1e-9)
        assertEquals(
            "Vc 119.74 + 0.75 x 95.00 = 190.99 kN; on the 0.87 this line carried it read 202.39",
            190.99, r.strapShearCapacity, 0.05
        )
    }

    @Test
    fun theSbcStirrupTermCarriesTheShearPhi() {
        val r = SBCStrapFooting().design(inputs)
        assertEquals("SBC 304-CR-18 Table 5.3.1b: V = 71.43 x 1.7", 121.43, r.strapShear, 0.01)
        assertEquals(190.99, r.strapShearCapacity, 0.05)
    }

    @Test
    fun theEcpStirrupTermKeepsItsGammaS() {
        val r = ECPStrapFooting().design(inputs)
        assertEquals(114.29, r.strapShear, 0.01)
        // This lane does not design at the 600 mm floor. The engine sizes the strap beam as
        // roundUp(max(dReq + cover, 600), 50) - StrapFootingDesignEngine line 475 - and for this input set dReq + 75
        // lands above 675, so the beam is 700 mm and d = 625. The earlier version of this test reasoned at 600/525,
        // which is not the depth the lane chooses, so its 185.49 was never this lane's number.
        //   Vc = 0.12 x sqrt(25/1.5) x 400 x 625 / 1000 = 0.4899 x 400 x 625 / 1000 = 122.48 kN
        //   fy Av d / (s x 1000) = 360 x 100.53 x 625 / (200 x 1000) = 113.10 kN, x 1/1.15 = 98.35 kN
        //   Vn = 122.48 + 98.35 = 220.83 kN
        assertEquals(700.0, r.strapBeam.depth, 1e-9)
        assertEquals(
            "Vc 122.48 + (360/1.15) x 100.53 x 625 / (200 x 1000) = 122.48 + 98.35 = 220.83 kN at d = 625 (700 mm beam)",
            220.83, r.strapShearCapacity, 0.05
        )
    }

    @Test
    fun theTwoCodesDoNotShareOneFactor() {
        // The depth is pinned here on purpose. Left to the engine the two lanes choose different beams - ACI lands on
        // the 600 mm floor, ECP on 700 mm - and a difference taken across two depths says nothing about the factor.
        // The earlier version of this test compared 190.99 with 220.83 and called the -29.83 a factor: it was a 525 mm
        // beam against a 625 mm one.
        val fixed = StrapFootingDesignEngine.Inputs(
            column1Load = 500.0, column2Load = 300.0, distanceBetweenColumns = 4000.0,
            column1Width = 300.0, column1Depth = 500.0, column2Width = 300.0, column2Depth = 500.0,
            soilBearingCapacity = 150.0, fcu = 25.0, fy = 360.0, strapBeamWidth = 400.0,
            strapBeamDepth = 600.0
        )
        val aci = ACIStrapFooting().design(fixed)
        val ecp = ECPStrapFooting().design(fixed)
        assertEquals(525.0, aci.strapBeam.depth - 75.0, 1e-9)
        // At one depth and one spacing the two numbers still cannot come from one constant. Vc itself is per-code
        // (119.74 against 102.88), and the stirrup factor is per-code (0.75 against 1/1.15): 119.74 + 71.25 = 190.99
        // against 102.88 + 82.61 = 185.49. A single 0.87 on both lanes gives 202.39 and 185.53, which is the pair the
        // engine printed before this change.
        assertEquals(
            "190.99 and 185.49 differ by 5.50 = (119.74 - 102.88) + (71.25 - 82.61); one constant cannot produce both",
            5.50, aci.strapShearCapacity - ecp.strapShearCapacity, 0.05
        )
    }

    @Test
    fun theAciSectionTheOldFactorSignedOffIsNotSafe() {
        val r = ACIStrapFooting().design(atLoad(1400.0, 600.0))
        assertEquals(320.0, r.strapShear, 0.01)
        assertEquals(75.0, r.strapBeam.stirrupSpacing, 1e-9)
        assertEquals(
            "Vc 119.74 + 0.75 x 253.34 = 309.74 kN; on 0.87 it read 340.14 and the row passed a 320.0 kN demand",
            309.74, r.strapShearCapacity, 0.05
        )
        assertTrue(
            "the demand is above the code's capacity, so the row must fail: ${r.strapShear} against ${r.strapShearCapacity}",
            r.strapShear > r.strapShearCapacity
        )
    }

    @Test
    fun theEcpSectionAtTheSameInputPasses() {
        val r = ECPStrapFooting().design(atLoad(1400.0, 600.0))
        assertEquals("1/1.15 was already this lane's factor: 323.28 on 0.87, 323.17 now", 323.17, r.strapShearCapacity, 0.05)
        assertTrue("${r.strapShear} against ${r.strapShearCapacity}", r.strapShear <= r.strapShearCapacity)
    }

    @Test
    fun theAciSpacingIsTheCodesNotTheWiderOne() {
        val r = ACIStrapFooting().design(atLoad(840.0, 600.0))
        assertEquals(192.0, r.strapShear, 0.01)
        assertEquals(
            "sReq = 0.75 x 262.94 = 197.2 mm, rounded down to 175 mm; on 0.87 it was 228.8 mm, over the 200 mm cap, " +
                "and the row printed Ø8@200",
            175.0, r.strapBeam.stirrupSpacing, 1e-9
        )
        assertEquals(201.17, r.strapShearCapacity, 0.05)
    }
}
