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
 *  fc = 30/1.5 = 20;  m = 400/(0.85 x 20) = 23.529
 *  dia 12: d = 300 - 20 - 8 - 6 = 266 mm;  Rn = 27e6/(0.9 x 150 x 266^2) = 2.8266
 *  rho = (1 - sqrt(1 - 2 x 23.529 x 2.8266/400))/23.529 = 0.007778;  As = 0.007778 x 150 x 266 = 310.36 mm2
 *  minimum steel (ECP 203-2025 Eq 4-9, p.4-10) = max(0.225 sqrt(30)/400, 1.1/400) x 150 x 266 = 122.9 mm2 < As
 *  3 dia 12 = 339.29 mm2;  bars per row = floor((150 - 2 x 28 + 25)/(12 + 25)) = 3 (El-Leithy p.3), one row, d stays 266
 *  a = 339.29 x 400/(0.85 x 20 x 150) = 53.22 mm;  phiMn = 0.9 x 339.29 x 400 x (266 - 26.61)/1e6 = 29.24 kN.m >= 27
 *  Vc = 0.16 sqrt(20) x 150 x 266 /1000 = 28.55 kN (ECP 203-2025 Eq 4-29, p.4-19) >= 18
 */
class WaffleRibHandCalcTest {
    @Test fun `ECP rib matches the hand calculation`() {
        val r = ECPWaffleSlabDesign().designRib(30.0, 400.0, 150.0, 300.0, 600.0, 6000.0, 10.0, LoadCombination.DEAD_LIVE)
        assertEquals(3, r.flexureReinforcement.bars)
        assertEquals(12, r.flexureReinforcement.diameter)
        assertEquals(310.36, r.flexureReinforcement.requiredArea, 0.05)
        assertEquals(339.29, r.flexureReinforcement.providedArea, 0.01)
        assertEquals(28.55, r.shearReinforcement.concreteShearCapacity, 0.01)
        assertEquals(27.0 / 29.24, r.utilizationRatio, 0.01)
        assertTrue(r.isSafe)
    }

    @Test fun `rib load is not factored twice and scales with spacing`() {
        val a = ECPWaffleSlabDesign().designRib(30.0, 400.0, 150.0, 300.0, 600.0, 6000.0, 10.0, LoadCombination.DEAD_LIVE)
        val b = ECPWaffleSlabDesign().designRib(30.0, 400.0, 150.0, 300.0, 1200.0, 6000.0, 10.0, LoadCombination.DEAD_LIVE)
        // doubling the spacing doubles w, so Vu goes 18 -> 36 kN and exceeds Vc 28.55 kN
        assertTrue(a.isSafe)
        assertFalse(b.isSafe)
    }

    @Test fun `SBC rib never passes while shear is not computed`() {
        val r = SBCWaffleSlabDesign().designRib(30.0, 400.0, 150.0, 300.0, 600.0, 6000.0, 10.0, LoadCombination.DEAD_LIVE)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("not computed") })
    }
}
