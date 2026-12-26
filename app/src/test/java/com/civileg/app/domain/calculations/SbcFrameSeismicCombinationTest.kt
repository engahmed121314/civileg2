package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.sbc.SbcFrameSeismicCombinations
import com.civileg.app.domain.calculations.sbc.SbcLoadCombinations301
import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

/**
 * The seismic combination of SBC 304 Table 5.3.1 (e) and (g) on the frame path: the factors, the Ev term, and the
 * three states in which the engine refuses to form a seismic combination rather than running one with a term at zero.
 *
 * The beam below is simply supported, L = 6 m. Its EQ case is a UDL in the same direction as the gravity load, which
 * is not how an earthquake reaches a beam; the arithmetic is chosen so every number can be checked by hand, and what
 * the test is about is the factor path, not the direction of the seismic force.
 */
class SbcFrameSeismicCombinationTest {

    private val nodes = listOf(
        FrameNode(1, 0.0, 0.0, SupportType.Pin),
        FrameNode(2, 6.0, 0.0, SupportType.Roller)
    )
    private val members = listOf(
        FrameMember(
            1, 1, 2, FrameMaterialType.Concrete, FrameMemberType.Beam,
            ConcreteSectionProps(300.0, 500.0, 25.0, 400.0, 50.0)
        )
    )

    private fun settings(
        sds: Double? = 0.6,
        rho: Double? = 1.3,
        code: DesignCode = DesignCode.SBC,
        combos: List<LoadCombinationFrame> = listOf(LoadCombinationFrame("1.4D", 1.4, 0.0, 0.0))
    ) = FrameAnalysisSettings(
        designCode = code, sds = sds, redundancyRho = rho, loadCombinations = combos
    )

    @Test
    fun factors_carryEvInTheDeadLoadFactor_andRhoInTheSeismicFactor() {
        // SDS = 0.6, rho = 1.3. 12.4.2.3.1 Eq 12-5: (1.2 + 0.2 x 0.6) = 1.32 in combination 5, (0.9 - 0.12) = 0.78 in 7.
        val f = SbcLoadCombinations301.seismicFactors(0.6, 1.3)
        val e = f.first { it.comboId == "5 (+E)" }
        assertEquals(1.32, e.dlFactor, 1e-12)
        assertEquals(1.0, e.llFactor, 1e-12)
        assertEquals(1.3, e.qeFactor, 1e-12)
        val g = f.first { it.comboId == "7 (-E)" }
        assertEquals(0.78, g.dlFactor, 1e-12)
        assertEquals(0.0, g.llFactor, 1e-12)
        assertEquals(-1.3, g.qeFactor, 1e-12)
        // SDS <= 0.125 drops Ev (12.4.2.2): 1.2 and 0.9 with no SDS term.
        val low = SbcLoadCombinations301.seismicFactors(0.1, 1.0)
        assertEquals(1.2, low.first { it.comboId == "5 (+E)" }.dlFactor, 1e-12)
        assertEquals(0.9, low.first { it.comboId == "7 (+E)" }.dlFactor, 1e-12)
    }

    @Test
    fun combinationNames_carryTheSbc304EquationLetter() {
        val combos = SbcFrameSeismicCombinations.of(0.6, 1.0)
        assertEquals(4, combos.size)
        assertEquals(2, combos.count { SbcFrameSeismicCombinations.clauseOf(it.name) == SbcFrameSeismicCombinations.CLAUSE_E })
        assertEquals(2, combos.count { SbcFrameSeismicCombinations.clauseOf(it.name) == SbcFrameSeismicCombinations.CLAUSE_G })
        // Both directions are their own combination, so the reversed case is a solve, not a negated result.
        assertEquals(2, combos.count { it.eqFactor > 0.0 })
        assertEquals(2, combos.count { it.eqFactor < 0.0 })
        assertTrue(combos.all { it.wlFactor == 0.0 })
    }

    @Test
    fun eqCase_isFactored_andTheGoverningCombinationNamesItsEquation() {
        // DL UDL 10 kN/m: M = 10 x 36 / 8 = 45 kN.m. EQ UDL 5 kN/m: M = 5 x 36 / 8 = 22.5 kN.m.
        // (e) with SDS 0.6, rho 1.3: w = 1.32 x 10 + 1.3 x 5 = 19.7 kN/m -> M = 19.7 x 36 / 8 = 88.65 kN.m.
        // (g) with -QE:              w = 0.78 x 10 - 1.3 x 5 = 1.3 kN/m -> M = 1.3 x 36 / 8 = 5.85 kN.m.
        // 1.4D:                      w = 14 kN/m          -> M = 14 x 36 / 8 = 63 kN.m. Gravity rows do not see EQ.
        val loads = listOf(
            MemberLoad(1, MemberLoadType.UDL, 10.0, 0.0, "DL"),
            MemberLoad(1, MemberLoadType.UDL, 5.0, 0.0, "EQ")
        )
        val r = FrameAnalysisEngine.solveFrame(nodes, members, emptyList(), loads, settings())
        assertTrue(r.errorMessage, r.isSolved)
        // One stored row plus four seismic rows.
        assertEquals(5, r.combinationSolves.size)
        val env = r.loadEnvelopes.single()
        assertEquals(88.65, env.maxMoment, 0.3)
        assertEquals(SbcFrameSeismicCombinations.CLAUSE_E, SbcFrameSeismicCombinations.clauseOf(env.governingMomentCombination))
        val gSolve = r.combinationSolves.first {
            SbcFrameSeismicCombinations.clauseOf(it.combination) == SbcFrameSeismicCombinations.CLAUSE_G &&
                it.combination.contains("-QE")
        }
        assertEquals(5.85, gSolve.memberDiagrams.single().momentDiagram.maxOf { it.value }, 0.3)
    }

    @Test
    fun earthquakeCase_withoutSds_isRefused_notRunAtZero() {
        val loads = listOf(MemberLoad(1, MemberLoadType.UDL, 5.0, 0.0, "EQ"))
        val r = FrameAnalysisEngine.solveFrame(nodes, members, emptyList(), loads, settings(sds = null))
        assertFalse(r.isSolved)
        assertTrue(r.errorMessage!!.contains("SDS"))
    }

    @Test
    fun earthquakeCase_withoutRho_isRefused_notRunAtOne() {
        val loads = listOf(MemberLoad(1, MemberLoadType.UDL, 5.0, 0.0, "EQ"))
        val r = FrameAnalysisEngine.solveFrame(nodes, members, emptyList(), loads, settings(rho = null))
        assertFalse(r.isSolved)
        assertTrue(r.errorMessage!!.contains("ρ") || r.errorMessage!!.contains("rho"))
    }

    @Test
    fun earthquakeCombination_withoutAnEqCase_isRefused() {
        // A stored combination that carries an earthquake factor while the model has no EQ load would run as a static
        // combination wearing a seismic name - and pass.
        val combos = listOf(LoadCombinationFrame("1.2D + 1.0E + 1.0L", 1.32, 1.0, 0.0, eqFactor = 1.3))
        val loads = listOf(MemberLoad(1, MemberLoadType.UDL, 10.0, 0.0, "DL"))
        val r = FrameAnalysisEngine.solveFrame(nodes, members, emptyList(), loads, settings(combos = combos))
        assertFalse(r.isSolved)
        assertTrue(r.errorMessage!!.contains("1.2D + 1.0E + 1.0L"))
    }

    @Test
    fun earthquakeCase_underAnotherCode_isRefused() {
        val loads = listOf(MemberLoad(1, MemberLoadType.UDL, 5.0, 0.0, "EQ"))
        val r = FrameAnalysisEngine.solveFrame(nodes, members, emptyList(), loads, settings(code = DesignCode.ECP))
        assertFalse(r.isSolved)
        assertTrue(r.errorMessage!!.contains("SBC 301"))
    }

    @Test
    fun unknownLabel_isStillRefused() {
        val loads = listOf(MemberLoad(1, MemberLoadType.UDL, 5.0, 0.0, "SDL"))
        val r = FrameAnalysisEngine.solveFrame(nodes, members, emptyList(), loads, settings())
        assertFalse(r.isSolved)
        assertTrue(r.errorMessage!!.contains("SDL"))
    }
}
