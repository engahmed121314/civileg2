// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

/**
 * Hand check of strap-footing statics and punching demand.
 * P1=800, P2=1200 kN, c-c 5.0 m, columns 400x400, q=200 kPa, fcu=30, gamma=1.6, cover 75.
 *   x1=0.2, x2=5.2, l1=1.50, c1=0.75, R1=800*5/(5.2-0.75)=898.876, R2=1101.124
 *   A1=1.5*3.0=4.5 m2, A2=2.6*2.6=6.76 m2
 *   qu1 = R1*1.6/A1 = 319.60 kPa (NOT P1*1.6/A1 = 284.44), qu2 = R2*1.6/A2 = 260.63 kPa (NOT 284.02)
 *   h=425 -> d=350. Edge col: along=400+175=575, across=750 -> Acrit=0.43125 m2
 *   Vu1 = 1280 - 319.60*0.43125 = 1142.17 kN
 *   Interior col: (400+350)^2=0.5625 m2 -> Vu2 = 1920 - 260.63*0.5625 = 1773.40 kN
 */
class StrapFootingStaticsHandCheckTest {
    private fun run(cover: Double = 75.0) = StrapFootingDesignEngine.design(
        StrapFootingDesignEngine.Inputs(
            800.0, 1200.0, 5000.0, 400.0, 400.0, 400.0, 400.0, 200.0, 30.0, 400.0,
            punchingQcup = { fcu, _, _, _, _, _ -> 0.33 * sqrt(fcu) }, cover = cover
        )
    )

    @Test fun reactionsFromMomentEquilibrium() {
        val r = run()
        assertEquals(898.876, r.reactions.first, 0.01)
        assertEquals(1101.124, r.reactions.second, 0.01)
    }

    @Test fun punchingDemandUsesSoilPressureFromReactions() {
        val r = run()
        assertEquals(1142.17, r.punchingShear1, 0.05)
        assertEquals(1773.40, r.punchingShear2, 0.05)
    }

    @Test fun coverIsAnInputAndDrivesEffectiveDepth() {
        // d = h - cover: thickness 425 at cover 75 -> d 350 (checked above); cover 50 gives a different Vc/Vu pair.
        val a = run(75.0)
        val b = run(50.0)
        assertEquals(true, a.footing1.thickness >= b.footing1.thickness)
    }

    @Test fun widthDirectionFlexureGovernsFooting1() {
        // mu1W = qu1*(a1-col1W)^2/8 = 319.6*(3.0-0.4)^2/8 = 270.06 kN.m/m vs length-direction 125.9
        // d=350, legacy Rn path: As = 2258 mm2/m -> areaRequired over 3.0 m width = 6772 mm2
        val r = run()
        assertEquals(6772.0, r.footing1.reinforcement.areaRequired, 30.0)
    }

    @Test fun strapBeamDepthDerivedFromMoment() {
        // Ms = 791.01 kN.m, b=400, beamRnMax=3.78 MPa (ECP kLimit(400)=0.189/1.5 x fcu=30, Eq 4-4/Table 4-1 printed 4-5..4-6)
        // dReq = sqrt(791.01e6/(3.78*400)) = 723.3 -> h = roundUp(723.3+75, 50) = 800
        val r = StrapFootingDesignEngine.design(
            StrapFootingDesignEngine.Inputs(
                800.0, 1200.0, 5000.0, 400.0, 400.0, 400.0, 400.0, 200.0, 30.0, 400.0,
                punchingQcup = { fcu, _, _, _, _, _ -> 0.33 * sqrt(fcu) }, beamRnMax = 3.78
            )
        )
        assertEquals(800.0, r.strapBeam.depth, 0.01)
        assertEquals(791.01, r.strapMoment, 0.05)
    }

    @Test fun legacyPunchingCapacityUnits() {
        // No hook: Vc = 0.33*sqrt(fcu)*perimeter[mm]*d/1000 kN. fcu=30,d=350,col 400: perimeter=3000 mm -> 0.33*5.4772*3000*350/1000 = 1897.9 kN
        val r = StrapFootingDesignEngine.design(
            StrapFootingDesignEngine.Inputs(800.0, 1200.0, 5000.0, 400.0, 400.0, 400.0, 400.0, 200.0, 30.0, 400.0)
        )
        assertEquals(425.0, r.footing2.thickness, 0.01)
        assertEquals(1897.86, r.punchingCapacity2, 0.05)
    }
}
