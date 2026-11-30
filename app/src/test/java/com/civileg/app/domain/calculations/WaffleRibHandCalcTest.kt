package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand calculation, ECP waffle rib. fcu 30, fy 400, bw 150, h 300, s 600, L 6000 mm, factored wu 10 kN/m2 (passed in once).
 *  w = 10 x 0.6 = 6 kN/m;  Mu = 6 x 6^2 / 8 = 27.00 kN.m;  Vu = 6 x 6 / 2 = 18.00 kN
 *  ECP 203-2025 flexure (Eq 4-1, 4-2 p.4-4/4-5; no phi): fyd = 400/1.15 = 347.83, fcd = 0.67 x 30/1.5 = 13.40
 *  dia 12: d = 300 - 20 - 8 - 6 = 266 mm;  Mu = x (d - x/(2 fcd b)), x = As fyd:
 *  x = fcd b (d - sqrt(d^2 - 2Mu/(fcd b))) = 2010 x (266 - sqrt(70756 - 26865.7)) = 2010 x (266 - 209.50) = 113564 N
 *  As = 113564/347.83 = 326.50 mm2;  z = 266 - 113564/(2 x 2010) = 237.75 < 0.95d = 252.7
 *  minimum steel (Eq 4-9, p.4-10) = max(0.225 sqrt(30)/400, 1.1/400) x 150 x 266 = 122.9 mm2 < As
 *  3 dia 12 = 339.29 mm2;  bars per row = floor((150 - 2 x 28 + 25)/(12 + 25)) = 3 (El-Leithy p.3), one row, d stays 266
 *  a = 339.29 x 347.83/(13.4 x 150) = 58.71 mm;  Mn = 339.29 x 347.83 x (266 - 29.36)/1e6 = 27.93 kN.m >= 27
 *  Mumax = Rmax fcu b d^2/gc = 0.189 x 30 x 150 x 266^2/1.5/1e6 = 40.12 kN.m (Eq 4-4 p.4-5, Table 4-1 p.4-6) >= 27
 *  Vc = 0.16 sqrt(fcu/1.5) = 0.16 sqrt(20) x 150 x 266 /1000 = 28.55 kN (ECP 203-2025 Eq 4-29, p.4-19) >= 18
 */
class WaffleRibHandCalcTest {
    @Test fun `ECP rib matches the hand calculation`() {
        val r = ECPWaffleSlabDesign().designRib(30.0, 400.0, 150.0, 300.0, 600.0, 6000.0, 10.0, LoadCombination.DEAD_LIVE)
        assertEquals(3, r.flexureReinforcement.bars)
        assertEquals(12, r.flexureReinforcement.diameter)
        assertEquals(326.50, r.flexureReinforcement.requiredArea, 0.05)
        assertEquals(339.29, r.flexureReinforcement.providedArea, 0.01)
        assertEquals(28.55, r.shearReinforcement.concreteShearCapacity, 0.01)
        assertEquals(27.0 / 27.93, r.utilizationRatio, 0.01)
        assertTrue(r.isSafe)
    }

    @Test fun `rib load is not factored twice and scales with spacing`() {
        val a = ECPWaffleSlabDesign().designRib(30.0, 400.0, 150.0, 300.0, 600.0, 6000.0, 10.0, LoadCombination.DEAD_LIVE)
        val b = ECPWaffleSlabDesign().designRib(30.0, 400.0, 150.0, 300.0, 1200.0, 6000.0, 10.0, LoadCombination.DEAD_LIVE)
        // doubling the spacing doubles w, so Vu goes 18 -> 36 kN and exceeds Vc 28.55 kN
        assertTrue(a.isSafe)
        assertFalse(b.isSafe)
    }

}
