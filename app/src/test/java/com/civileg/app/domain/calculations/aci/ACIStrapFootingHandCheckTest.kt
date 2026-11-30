package com.civileg.app.domain.calculations.aci

import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Hand check, ACI strap footing (service loads size the plan, ultimate pressure drives punching).
 * P1=800, P2=1200 kN service, c-c 5.0 m, columns 400x400, soil 200 kPa, fcu 30 (f'c = 0.8*30 = 24), fy 420, gamma = 1.6 (ACI 1.2D+1.6L, engine uses max factor), cover 75.
 *   R1 = 800*5/(5.2-0.75) = 898.88, R2 = 1101.12 (service); footings 1.5x3.0 and 2.6x2.6
 *   qu1 = 898.88*1.6/4.5 = 319.60, qu2 = 1101.12*1.6/6.76 = 260.62 kPa
 * Punching, ACI 318 Table 22.6.5.2 (same table as SBC 304-CR-18 and 22.6.5.3 printed p.183): sqrt(f'c) = 4.899, term (a) 0.33*4.899 = 1.617 governs,
 *   phi*vc = 0.75*1.617 = 1.2125 MPa. Thickness search gives h = 525 mm, d = 450 mm for both footings.
 *   Edge (alpha_s 30): bo = 2*(400+225)+(400+450) = 2100 mm; Vu = 1.6*800 - 319.60*0.625*0.85 = 1110.2 kN; phiVc = 1.2125*2100*450/1000 = 1145.8 kN
 *   Interior: bo = 4*850 = 3400; Vu = 1920 - 260.62*0.85^2 = 1731.7 kN; phiVc = 1.2125*3400*450/1000 = 1855.2 kN
 * (Before: legacy 0.33*sqrt(fcu) with no phi gave 0.33*5.477 = 1.807 MPa, 49% above the phi*vc value.)
 */
class ACIStrapFootingHandCheckTest {
    private fun run() = ACIStrapFooting().design(
        StrapFootingDesignEngine.Inputs(800.0, 1200.0, 5000.0, 400.0, 400.0, 400.0, 400.0, 200.0, 30.0, 420.0)
    )

    @Test fun reactionsAndPlan() {
        val r = run()
        assertEquals(898.88, r.reactions.first, 0.01)
        assertEquals(1101.12, r.reactions.second, 0.01)
        assertEquals(3000.0, r.footing1.width, 0.01)
        assertEquals(1500.0, r.footing1.length, 0.01)
        assertEquals(2600.0, r.footing2.width, 0.01)
    }

    @Test fun punchingUsesPhiAndFcPrime() {
        val r = run()
        assertEquals(525.0, r.footing1.thickness, 0.01)
        assertEquals(1110.2, r.punchingShear1, 0.2)
        assertEquals(1145.8, r.punchingCapacity1, 0.5)
        assertEquals(1731.7, r.punchingShear2, 0.2)
        assertEquals(1855.2, r.punchingCapacity2, 0.5)
    }

    @Test fun footing1FlexureUsesFcPrimePhi() {
        // Width direction governs: Mu = 319.60*(3.0-0.4)^2/8 = 270.06 kN.m/m, d = 450, Rn = 270.06e6/(0.9*1000*450^2) = 1.482 MPa
        // rho = (0.85*24/420)*(1-sqrt(1-2*1.482/(0.85*24))) = 0.003667, As = 1649.9 mm2/m, over 3.0 m = 4949.8 mm2
        // (As,min = 0.0018*1000*525 = 945 mm2/m, Table 8.6.1.1 printed p.61, not governing)
        assertEquals(4949.8, run().footing1.reinforcement.areaRequired, 1.0)
    }
}
