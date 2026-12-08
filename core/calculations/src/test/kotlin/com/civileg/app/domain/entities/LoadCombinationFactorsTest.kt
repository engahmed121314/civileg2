package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit-D finding: LoadCombination entity carried stale ECP 203-2020 "§2-3-1" combos
 * and ACI-style SBC factors.
 * Sources: ECP 203-2025 ch.3 Eq[3-1]/[3-4]/[3-5]/[3-7] (printed pp. 2-3, 3-3);
 * SBC 304-CR-2018 Table 5.3.1 + note [1] (printed p.30).
 */
class LoadCombinationFactorsTest {
    @Test fun ecpWindUsesEq34() {
        // Eq[3-4]: U = 0.8(1.4D+1.6L+1.6W) = 1.12D+1.28L+1.28W
        val (d, l) = LoadCombination.DEAD_LIVE_WIND.getLoadFactors(DesignCode.ECP)
        assertEquals(1.12, d, 1e-9); assertEquals(1.28, l, 1e-9)
        assertEquals(1.12, LoadCombination.DEAD_LIVE_WIND.getFactorForCode(DesignCode.ECP), 1e-9)
    }
    @Test fun ecpEarthquakeUsesEq35AndEq37() {
        val (d, l) = LoadCombination.DEAD_LIVE_EARTHQUAKE.getLoadFactors(DesignCode.ECP)
        assertEquals(1.12, d, 1e-9); assertEquals(0.25, l, 1e-9) // Eq[3-5], alpha=0.25 residential
        assertEquals(0.9, LoadCombination.DEAD_EARTHQUAKE.getFactorForCode(DesignCode.ECP), 1e-9) // Eq[3-7]
    }
    @Test fun sbcDefaultGravityIs14D17L() {
        // SBC 304 Table 5.3.1: default 1.4D+1.7L; 1.2D+1.6L only with approved special inspection
        val (d, l) = LoadCombination.DEAD_LIVE.getLoadFactors(DesignCode.SBC)
        assertEquals(1.4, d, 1e-9); assertEquals(1.7, l, 1e-9)
        assertEquals(1.4, LoadCombination.DEAD_ONLY.getLoadFactors(DesignCode.SBC).first, 1e-9)
    }
    @Test fun aciFactorsUnchanged() {
        val (d, l) = LoadCombination.DEAD_LIVE.getLoadFactors(DesignCode.ACI)
        assertEquals(1.2, d, 1e-9); assertEquals(1.6, l, 1e-9)
    }

    @Test fun eachCodeCitationStatesThePairInForce() {
        // The citation and the arithmetic are two places stating one rule. SBC shipped ACI's 1.2D + 1.6L for a
        // while because nothing tied the two together; this ties them. The pair printed in the code reference
        // must be the pair LoadCombination applies for that code.
        val pair = Regex("""\((\d+\.\d+)D \+ (\d+\.\d+)L\)""")
        for (code in DesignCode.entries) {
            val ref = CodeProvisions.forCode(code).refLoadCombination
            val m = pair.find(ref) ?: error("no load pair in the $code citation: $ref")
            val (d, l) = LoadCombination.DEAD_LIVE.getLoadFactors(code)
            assertEquals("$code citation dead factor", d, m.groupValues[1].toDouble(), 1e-9)
            assertEquals("$code citation live factor", l, m.groupValues[2].toDouble(), 1e-9)
        }
    }

    @Test fun ecpCitationNamesTheClauseAndEquationThatCarryTheCombination() {
        // ECP 203 clause 3-2-1-1 item ب-1, Eq [3-1]. The string read "Section 2-3-1", which is the parent clause
        // in the print's own segment order and reads as a chapter 2 materials clause to anyone using the logical
        // order every other citation here uses.
        val ref = CodeProvisions.forCode(DesignCode.ECP).refLoadCombination
        assertTrue(ref, ref.contains("3-2-1-1"))
        assertTrue(ref, ref.contains("Eq [3-1]"))
        assertFalse("a clause read at the page is not unverified: $ref", ref.contains("clause not verified"))
    }

    @Test fun ecpListIncludesWind() {
        assertTrue(LoadCombination.getByCode(DesignCode.ECP).contains(LoadCombination.DEAD_LIVE_WIND))
    }
}
