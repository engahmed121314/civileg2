package com.civileg.app.domain.calculations.sbc

import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Hand check, SBC strap footing (service loads size the plan, ultimate pressure drives punching).
 * P1=800, P2=1200 kN service, c-c 5.0 m, columns 400x400, SBC 200 kPa, f'c = 30 as entered, fy 420, gamma = max(1.4, 1.7) = 1.7 (SBC 304-CR-18 Table 5.3.1b), cover 75.
 *   R1 = 800*5/(5.2-0.75) = 898.88, R2 = 1101.12 (service); footings 1.5x3.0 and 2.6x2.6
 *   qu1 = 898.88*1.7/4.5 = 339.58, qu2 = 1101.12*1.7/6.76 = 276.91 kPa
 * Punching, SBC 304-CR-18 Table 22.6.5.2 and 22.6.5.3: sqrt(f'c) = 5.4772, term (a) 0.33*5.4772 = 1.8075 governs,
 *   phi*vc = 0.75*1.8075 = 1.3556 MPa. Thickness search gives h = 525 mm (d = 450) for footing 1 and h = 500 mm (d = 425)
 *   for footing 2. Footing 1 at d = 425 does not hold: bo = 2*(400+212.5)+(400+425) = 2050 mm, phiVc 1181.1 kN against Vu 1188.4 kN.
 *   Edge (alpha_s 30), d = 450: bo = 2*(400+225)+(400+450) = 2100 mm; Vu = 1.7*800 - 339.58*0.625*0.85 = 1179.6 kN; phiVc = 1.3556*2100*450/1000 = 1281.0 kN
 *   Interior, d = 425: bo = 4*825 = 3300; Vu = 2040 - 276.91*0.825^2 = 1851.5 kN; phiVc = 1.3556*3300*425/1000 = 1901.2 kN
 * (Before: the legacy path used 0.33*sqrt(fcu) with no phi, which is 1.807 MPa at this fcu, 33% above the phi*vc value.)
 */
class SBCStrapFootingHandCheckTest {
    private fun run() = SBCStrapFooting().design(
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
        assertEquals(500.0, r.footing2.thickness, 0.01)
        assertEquals(1179.6, r.punchingShear1, 0.2)
        assertEquals(1281.0, r.punchingCapacity1, 0.5)
        assertEquals(1851.5, r.punchingShear2, 0.2)
        assertEquals(1901.2, r.punchingCapacity2, 0.5)
    }

    @Test fun footing1FlexureUsesFcPrimePhi() {
        // Width direction governs: Mu = 339.58*(3.0-0.4)^2/8 = 286.94 kN.m/m, d = 450 (h = 525), Rn = 286.94e6/(0.9*1000*450^2) = 1.5744 MPa
        // rho = (0.85*30/420)*(1-sqrt(1-2*1.5744/(0.85*30))) = 0.0038724, As = 1742.6 mm2/m, over 3.0 m = 5227.8 mm2
        // (As,min = 0.0018*1000*525 = 945 mm2/m, Table 8.6.1.1 printed, not governing)
        assertEquals(5227.8, run().footing1.reinforcement.areaRequired, 1.0)
    }
}
