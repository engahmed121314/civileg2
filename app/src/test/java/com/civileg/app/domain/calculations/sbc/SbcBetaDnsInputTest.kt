package com.civileg.app.domain.calculations.sbc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * beta_dns is an input on the SBC path too, not a constant.
 *
 * SBC 304 6.6.4.4.4(b) gives (EI)eff = (0.2 Ec Ig + Es Ise)/(1 + beta_dns), and 6.6.4.4.2 gives Pc = pi^2 (EI)eff/(k Lu)^2,
 * so Pc is inversely proportional to (1 + beta_dns) and nothing else here moves with it. The page used to hardcode 1.0
 * with a written reason - the sustained share is not an input on that page - which made the number safe but unchallengeable.
 * It is now a parameter defaulting to that same 1.0, so a designer who knows the sustained share can lower it and every
 * existing caller keeps the value it had.
 */
class SbcBetaDnsInputTest {

    private fun axis(betaDns: Double? = null) = SBCAdvancedColumn().calculateSlendernessEffect(
        axialLoad = 1000.0,
        moment = 200.0,
        widthMm = 400.0,
        depthMm = 400.0,
        effectiveLengthMm = 3000.0,
        fcPrime = 24.0,
        reinforcementAreaMm2 = 2400.0,
        betaDns = betaDns ?: 1.0
    )

    @Test
    fun `the default is the constant the page used to carry`() {
        // No betaDns argument means 1.0, which is what the hardcoded constant was: the same design gives the same delta.
        val explicit = SBCAdvancedColumn().calculateSlendernessEffect(
            1000.0, 200.0, 400.0, 400.0, 3000.0, 24.0, 2400.0, betaDns = 1.0
        )
        val byDefault = SBCAdvancedColumn().calculateSlendernessEffect(
            1000.0, 200.0, 400.0, 400.0, 3000.0, 24.0, 2400.0
        )
        assertEquals(explicit.delta, byDefault.delta, 0.0)
        assertEquals(explicit.designMoment, byDefault.designMoment, 0.0)
    }

    @Test
    fun `a lower sustained share raises the critical load by exactly 4 over 3`() {
        // (EI)eff divides by (1 + beta_dns) and Pc is linear in (EI)eff, so Pc(0.5) / Pc(1.0) = 2.0 / 1.5 = 4/3.
        // The delta is 1/(1 - Pu/(0.75 Pc)), so the load ratio r = 1 - 1/delta carries Pc: r(0.5)/r(1.0) = 3/4 exactly.
        val atHalf = axis(0.5)
        val atOne = axis(1.0)
        val rHalf = 1.0 - 1.0 / atHalf.delta
        val rOne = 1.0 - 1.0 / atOne.delta
        assertEquals(3.0 / 4.0, rHalf / rOne, 1e-9)
        assertTrue("a stiffer column magnifies less", atHalf.delta < atOne.delta)
        assertTrue("and the design moment follows it", atHalf.designMoment < atOne.designMoment)
    }

    @Test
    fun `a negative sustained share is refused`() {
        try {
            axis(-0.1)
            throw AssertionError("a negative beta_dns must be refused")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("beta_dns"))
        }
    }
}
