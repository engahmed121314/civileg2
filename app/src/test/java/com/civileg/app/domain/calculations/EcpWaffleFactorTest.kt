package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

/**
 * Audit-D findings #1/#2 (ECP waffle page):
 *  #1 designRib received the already-factored Wu (1.4D+1.6L) and multiplied by 1.4
 *     AGAIN in moment and shear (double factoring, ~40% spurious demand).
 *  #2 ACI-style phi (0.90 flexure / 0.75 shear) was applied ON TOP of ECP partial
 *     factors fc=fcu/1.5 - double reduction. ECP 203-2025 uses gamma only
 *     (Eq[3-15] gamma_c=1.50, gamma_s=1.15, printed p.5-3); rib flexure now uses the
 *     K-method and shear uses qcu = 0.24*sqrt(fcu/gamma_c) with no extra phi
 *     (Sec. 4-3-1-2, same form as the tank page).
 */
class EcpWaffleFactorTest {
    @Test fun ribSteelMatchesSingleFactoredKMethod() {
        val input = WaffleSlabDesign.WaffleSlabInput() // lx=6000, DL=LL=3, fcu=30, fy=400
        val r = ECPWaffleSlabDesign().design(input)
        val wu = 1.4 * 3.0 + 1.6 * 3.0
        val d = 300.0 - 20.0 - 10.0
        val mu = wu * 6000.0 * 6000.0 / 8.0 / 1000.0 * 1e6 // N.mm, singly factored
        val k = mu / (30.0 * 150.0 * d * d)
        val lever = if (0.25 - k / 0.893 > 0) d * (0.5 + sqrt(0.25 - k / 0.893)) else d * 0.7
        val expectedAs = mu / ((400.0 / 1.15) * lever)
        val actual = r.ribDesign!!.flexureReinforcement.requiredArea
        assertEquals(expectedAs, actual, expectedAs * 1e-9)
    }
}
