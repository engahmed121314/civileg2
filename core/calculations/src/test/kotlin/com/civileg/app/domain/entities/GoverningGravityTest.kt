package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The governing gravity combination per code.
 *
 * ACI 318 Table 5.3.1 prints both (5.3.1a) U = 1.4D and (5.3.1b) U = 1.2D + 1.6L, so the governing
 * combination is the greater of the two and 1.4D governs on its own whenever L < 0.125D. ECP 203-2025
 * 3-2-1-1 Eq 3-1 (1.4D + 1.6L) and SBC 304-CR-2018 Table 5.3.1 Eq 5.3.1b (1.4D + 1.7L) are each never
 * below 1.4D, so for those codes there is no maximum to form.
 *
 * No ACI print is held. The clause numbers come from the SBC 304-CR-2018 print, which reproduces the ACI
 * 318 clause set in SI, and the table itself from the web sources held for this repo; no ACI edition year
 * is claimed anywhere here. The SBC table is print-verified. Every number below is arithmetic on the
 * printed factors.
 */
class GoverningGravityTest {

    @Test
    fun aciDeadOnlyGovernsOnHeavyDeadLightLive() {
        // D = 22.5, L = 0.5: 1.4 x 22.5 = 31.5 against 1.2 x 22.5 + 1.6 x 0.5 = 27.8
        val g = CodeProvisions.governingGravity(DesignCode.ACI, 22.5, 0.5)
        assertEquals(31.5, g.factored, 1e-9)
        assertEquals(CodeProvisions.GravityCase.DEAD_ONLY, g.case)
        assertEquals("1.4D", g.expression)
        assertEquals(1.4, g.deadFactor, 1e-9)
        assertEquals(0.0, g.liveFactor, 1e-9)
        assertEquals(31.5, g.deadPart, 1e-9)
        assertEquals(0.0, g.livePart, 1e-9)
    }

    @Test
    fun aciPairGovernsWhenLiveIsHeavy() {
        // D = 10, L = 5: 1.4 x 10 = 14 against 1.2 x 10 + 1.6 x 5 = 20. The max must not have become a 1.4D switch.
        val g = CodeProvisions.governingGravity(DesignCode.ACI, 10.0, 5.0)
        assertEquals(20.0, g.factored, 1e-9)
        assertEquals(CodeProvisions.GravityCase.DEAD_AND_LIVE, g.case)
        assertEquals("1.2D + 1.6L", g.expression)
        assertEquals(1.2, g.deadFactor, 1e-9)
        assertEquals(1.6, g.liveFactor, 1e-9)
        assertEquals(12.0, g.deadPart, 1e-9)
        assertEquals(8.0, g.livePart, 1e-9)
    }

    @Test
    fun aciTieAtLiveEqualEighthDeadGoesToThePair() {
        // L = 0.125D is the crossover: 1.2D + 1.6 x 0.125D = 1.4D exactly. A tie names the pair, because the
        // pair is the combination the pages already printed and the dead-only term adds nothing at the tie.
        val d = 40.0
        val g = CodeProvisions.governingGravity(DesignCode.ACI, d, 0.125 * d)
        assertEquals(1.4 * d, g.factored, 1e-9)
        assertEquals(CodeProvisions.GravityCase.DEAD_AND_LIVE, g.case)
    }

    @Test
    fun aciGoverningIsNeverBelowEitherCombination() {
        for (d in listOf(0.0, 1.0, 7.5, 22.5, 40.0)) {
            for (l in listOf(0.0, 0.5, 2.0, 5.0, 20.0)) {
                val g = CodeProvisions.governingGravity(DesignCode.ACI, d, l)
                val deadOnly = 1.4 * d
                val pair = 1.2 * d + 1.6 * l
                assertTrue("D=$d L=$l gave ${g.factored}", g.factored >= deadOnly - 1e-9)
                assertTrue("D=$d L=$l gave ${g.factored}", g.factored >= pair - 1e-9)
                assertEquals(maxOf(deadOnly, pair), g.factored, 1e-9)
                assertEquals(g.factored, g.deadPart + g.livePart, 1e-9)
                assertEquals(g.factored, g.deadFactor * d + g.liveFactor * l, 1e-9)
            }
        }
    }

    @Test
    fun ecpTakesEq32WhileTheLiveLoadIsWithin75PerCentOfDead() {
        // ECP 203 3-2-1-1 Eq 3-2: U = 1.50(D + L) while L <= 0.75D. At D = 22.5, L = 0.5 that is 1.5 x 23.0 = 34.5
        // against Eq 3-1's 1.4 x 22.5 + 1.6 x 0.5 = 32.3, and Eq 3-2 is the greater for every ratio inside the band.
        val g = CodeProvisions.governingGravity(DesignCode.ECP, 22.5, 0.5)
        assertEquals(34.5, g.factored, 1e-9)
        assertEquals(CodeProvisions.GravityCase.UNIFORM, g.case)
        assertEquals("1.5(D + L)", g.expression)
        assertEquals(1.5, g.deadFactor, 1e-9)
        assertEquals(1.5, g.liveFactor, 1e-9)
        assertFalse(CodeProvisions.deadOnlyCanGovern(DesignCode.ECP))
    }

    @Test
    fun ecpFallsBackToEq31Above75PerCentOfDead() {
        // Above the ratio the print does not permit Eq 3-2, so Eq 3-1 is the only gravity combination.
        // D = 10, L = 9: the band fails (9 > 7.5) and 1.4 x 10 + 1.6 x 9 = 28.4 is the design load.
        val g = CodeProvisions.governingGravity(DesignCode.ECP, 10.0, 9.0)
        assertEquals(28.4, g.factored, 1e-9)
        assertEquals(CodeProvisions.GravityCase.DEAD_AND_LIVE, g.case)
        assertEquals("1.4D + 1.6L", g.expression)
    }

    @Test
    fun ecpBandEdgeIsInclusive() {
        // L = 0.75D exactly is inside the band the print states, and there Eq 3-2 is still the greater:
        // 1.5 x 17.5 = 26.25 against 1.4 x 10 + 1.6 x 7.5 = 26.0.
        val g = CodeProvisions.governingGravity(DesignCode.ECP, 10.0, 7.5)
        assertEquals(26.25, g.factored, 1e-9)
        assertEquals(CodeProvisions.GravityCase.UNIFORM, g.case)
    }

    @Test
    fun ecpGoverningIsNeverBelowEq31() {
        for (d in listOf(0.0, 1.0, 7.5, 22.5, 40.0)) {
            for (l in listOf(0.0, 0.5, 2.0, 5.0, 20.0)) {
                val g = CodeProvisions.governingGravity(DesignCode.ECP, d, l)
                assertTrue("D=$d L=$l gave ${g.factored}", g.factored >= 1.4 * d + 1.6 * l - 1e-9)
                assertEquals(g.factored, g.deadFactor * d + g.liveFactor * l, 1e-9)
            }
        }
    }

    @Test
    fun sbcFormsOnePairWithNoMaximum() {
        // SBC 304 Table 5.3.1 Eq 5.3.1b: U = 1.4D + 1.7L (footnote [1]'s reduced pair needs an approved
        // special-inspection professional the app cannot record).
        val g = CodeProvisions.governingGravity(DesignCode.SBC, 10.0, 5.0)
        assertEquals(14.0 + 8.5, g.factored, 1e-9)
        assertEquals(CodeProvisions.GravityCase.DEAD_AND_LIVE, g.case)
        assertEquals("1.4D + 1.7L", g.expression)
        assertFalse(CodeProvisions.deadOnlyCanGovern(DesignCode.SBC))
    }

    @Test
    fun printedExpressionNamesTheCombinationForEachCode() {
        assertEquals("max(1.4*DL, 1.2*DL + 1.6*LL)", CodeProvisions.gravityExpression(DesignCode.ACI))
        assertEquals("1.4*DL + 1.6*LL, or 1.5*(DL + LL) while L <= 75% of DL", CodeProvisions.gravityExpression(DesignCode.ECP))
        assertEquals("1.4*DL + 1.7*LL", CodeProvisions.gravityExpression(DesignCode.SBC))
        assertTrue(CodeProvisions.deadOnlyCanGovern(DesignCode.ACI))
    }
}
