package com.civileg.app.domain.calculations.sbc

import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Hand check, SBC strap footing (service loads size the plan, ultimate pressure drives punching).
 * P1=800, P2=1200 kN service, c-c 5.0 m, columns 400x400, SBC 200 kPa, fcu 30 (f'c = 0.8*30 = 24), fy 420, gamma = max(1.4, 1.7) = 1.7 (SBC 304-CR-18 Table 5.3.1b), cover 75.
 *   R1 = 800*5/(5.2-0.75) = 898.88, R2 = 1101.12 (service); footings 1.5x3.0 and 2.6x2.6
 *   qu1 = 898.88*1.7/4.5 = 339.58, qu2 = 1101.12*1.7/6.76 = 276.91 kPa
 * Punching, SBC 304-CR-18 Table 22.6.5.2 and 22.6.5.3: sqrt(f'c) = 4.899, term (a) 0.33*4.899 = 1.617 governs,
 *   phi*vc = 0.75*1.617 = 1.2125 MPa. Thickness search gives h = 550 mm (d = 475) for footing 1 and h = 525 mm (d = 450) for footing 2
 *   (at 1.6 both were 525; at 1.7 footing 1 no longer passes at d = 450: Vu 1176.7 vs phiVc 1145.8 kN).
 *   Edge (alpha_s 30), d = 475: bo = 2*(400+237.5)+(400+475) = 2150 mm; Vu = 1.7*800 - 339.58*0.6375*0.875 = 1170.6 kN; phiVc = 1.2125*2150*475/1000 = 1238.3 kN
 *   Interior, d = 450: bo = 4*850 = 3400; Vu = 2040 - 276.91*0.85^2 = 1839.9 kN; phiVc = 1.2125*3400*450/1000 = 1855.2 kN
 * (Before: legacy 0.33*sqrt(fcu) with no phi gave 0.33*5.477 = 1.807 MPa, 49% above the phi*vc value.)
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
        assertEquals(550.0, r.footing1.thickness, 0.01)
        assertEquals(525.0, r.footing2.thickness, 0.01)
        assertEquals(1170.6, r.punchingShear1, 0.2)
        assertEquals(1238.3, r.punchingCapacity1, 0.5)
        assertEquals(1839.9, r.punchingShear2, 0.2)
        assertEquals(1855.2, r.punchingCapacity2, 0.5)
    }

    @Test fun footing1FlexureUsesFcPrimePhi() {
        // Width direction governs per metre: Mu = 339.58*(3.0-0.4)^2/8 = 286.94 kN.m/m, d = 475 (h = 550),
        // Rn = 286.94e6/(0.9*1000*475^2) = 1.413 MPa, rho = (0.85*24/420)*(1-sqrt(1-2*1.413/(0.85*24))) = 0.003490,
        // As = 1657.7 mm2/m. Those bars span the 3.0 m width and are spaced along the 1.5 m length, so the total is
        // 1657.7 x 1.5 = 2486.5 mm2 -> 13 bars at 115.4 mm. (The old pin read 1657.7 x 3.0 = 4973, the rate over the
        // dimension the bars do not span. As,min = 0.0018*1000*550 = 990 mm2/m, Table 8.6.1.1 printed, not governing.)
        assertEquals(2486.5, run().footing1.reinforcementAcross.areaRequired, 1.0)
        assertEquals(3522.3, run().footing1.reinforcement.areaRequired, 1.0)   // length direction, over the 3.0 m width
    }
}
