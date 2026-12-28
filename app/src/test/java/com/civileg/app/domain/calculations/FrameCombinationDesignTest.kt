package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

/**
 * The design is run once per combination, and each combination's verdict is computed on its own envelope.
 *
 * Beam below: simply supported, L = 6 m, 300 x 500, positive load = downward. One dead-load UDL of 10 kN/m, and two
 * combinations that differ only in its factor:
 *   A: DL x 1.0 -> w = 10 kN/m, M = wL^2/8 = 45 kN.m,  V = wL/2 = 30 kN
 *   B: DL x 4.0 -> w = 40 kN/m, M = wL^2/8 = 180 kN.m, V = wL/2 = 120 kN
 *
 * Before this, every combination's design was computed on the envelope over all of them, so A's card printed A's
 * forces beside a verdict computed on B's 180 kN.m, classified as governing combination "B". The tests below fail on
 * that shape: they ask for a verdict that differs where the combinations differ, not for two non-empty lists.
 */
class FrameCombinationDesignTest {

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
    private val settings = FrameAnalysisSettings(
        loadCombinations = listOf(
            LoadCombinationFrame("A", 1.0, 0.0, 0.0),
            LoadCombinationFrame("B", 4.0, 0.0, 0.0)
        )
    )
    private val loads = listOf(MemberLoad(1, MemberLoadType.UDL, 10.0, 0.0, "DL"))

    private fun solve() = FrameAnalysisEngine.solveFrame(nodes, members, emptyList(), loads, settings)

    /** The design pass the view model runs for one combination: its own forces, diagrams and envelope. */
    private fun design(solve: CombinationSolve): List<ConcreteMemberDesignResult> =
        ConcreteFrameDesign.designAllConcreteMembers(
            members, solve.memberEndForces, solve.memberDiagrams, settings.designCode,
            solve.envelopes, nodes, settings.columnBracing
        )

    @Test
    fun eachCombination_carriesItsOwnEnvelope_notTheOneOverAllOfThem() {
        val r = solve()
        assertTrue(r.isSolved)
        assertEquals(listOf("A", "B"), r.combinationSolves.map { it.combination })

        val a = r.combinationSolves[0].envelopes.single()
        val b = r.combinationSolves[1].envelopes.single()
        // Hand numbers. The envelope over both is B's 180, and before this A carried that number too.
        assertEquals(45.0, a.maxMoment, 0.3)
        assertEquals(180.0, b.maxMoment, 0.3)
        assertEquals(30.0, a.maxShear, 0.3)
        assertEquals(120.0, b.maxShear, 0.3)
        // A one-combination fold names that combination as its own governor; it cannot name the other one.
        assertEquals("A", a.governingMomentCombination)
        assertEquals("B", b.governingMomentCombination)
        // The envelope over every combination is unchanged by any of this.
        val all = r.loadEnvelopes.single()
        assertEquals(180.0, all.maxMoment, 0.3)
        assertEquals("B", all.governingMomentCombination)
    }

    @Test
    fun theTwoCombinations_designToDifferentVerdicts() {
        val r = solve()
        val a = design(r.combinationSolves[0]).single()
        val b = design(r.combinationSolves[1]).single()

        // Each verdict is computed on its own combination's numbers and says so.
        assertEquals(45.0, a.maxMoment, 0.3)
        assertEquals(180.0, b.maxMoment, 0.3)
        assertEquals("A", a.governingMomentCombination)
        assertEquals("B", b.governingMomentCombination)
        // The verdicts differ where the combinations differ. Required steel is monotonic in the design moment, so B
        // cannot need less than A; the utilization is not asserted to order the two, because the provided bars step in
        // discrete sizes and a larger step can carry more than the moment ratio.
        assertTrue(
            "B designs on 180 kN.m and A on 45, so B cannot require less steel: A=${a.asRequired}, B=${b.asRequired}",
            b.asRequired >= a.asRequired
        )
        assertNotEquals(a.momentUtilization, b.momentUtilization, 1e-9)
        // Not two copies of the same result, which is what a loop that ignored the combination would produce.
        assertNotEquals(a, b)
    }

    @Test
    fun theDesignForOneCombination_isNotTheEnvelopeDesign() {
        val r = solve()
        val envelope = ConcreteFrameDesign.designAllConcreteMembers(
            members, r.memberEndForces, r.memberDiagrams, settings.designCode,
            r.loadEnvelopes, nodes, settings.columnBracing
        ).single()
        val a = design(r.combinationSolves[0]).single()

        // The trap this change exists to remove: A's verdict printed beside a classification taken over all of them.
        assertEquals("B", envelope.governingMomentCombination)
        assertEquals("A", a.governingMomentCombination)
        assertEquals(180.0, envelope.maxMoment, 0.3)
        assertEquals(45.0, a.maxMoment, 0.3)
        assertNotEquals(envelope.momentUtilization, a.momentUtilization, 1e-9)
        assertNotEquals(envelope, a)
    }

    @Test
    fun forCombination_swapsTheForces_theEnvelope_andTheDesignsTogether() {
        val r = solve()
        val designed = r.copy(
            combinationSolves = r.combinationSolves.map { solve ->
                solve.copy(concreteDesignResults = design(solve))
            }
        )

        // The base result is the envelope design, and it says so.
        assertNull(designed.designCombination)
        assertTrue(designed.designedOnEnvelope)

        val a = designed.forCombination("A")
        assertEquals("A", a.designCombination)
        assertFalse(a.designedOnEnvelope)
        assertEquals(45.0, a.loadEnvelopes.single().maxMoment, 0.3)
        assertEquals(45.0, a.concreteDesignResults.single().maxMoment, 0.3)
        assertEquals("A", a.concreteDesignResults.single().governingMomentCombination)
        // Forces, envelope and design all come from A: no field is left behind on the envelope.
        assertEquals(designed.combinationSolves[0].memberEndForces, a.memberEndForces)
        assertEquals(designed.combinationSolves[0].concreteDesignResults, a.concreteDesignResults)

        val b = designed.forCombination("B")
        assertEquals("B", b.designCombination)
        assertEquals(180.0, b.loadEnvelopes.single().maxMoment, 0.3)
        assertNotEquals(a.concreteDesignResults, b.concreteDesignResults)

        // The base solve is still the base solve, and an unknown name changes nothing.
        assertEquals(designed, designed.forCombination(null))
        assertEquals(designed, designed.forCombination("no such combination"))
    }

    @Test
    fun aCombinationWhoseDesignsWereNeverComputed_isShownUnchanged_notHalfSwapped() {
        // The result before the design pass: forces per combination, no designs anywhere.
        val r = solve()
        val undsigned = r.forCombination("A")
        assertNull(undsigned.designCombination)
        // Its forces did move - that is what the selector has always done - but nothing claims a per-combination
        // verdict, because none was computed.
        assertEquals(r.combinationSolves[0].memberEndForces, undsigned.memberEndForces)
        assertEquals(r.loadEnvelopes, undsigned.loadEnvelopes)
        assertTrue(undsigned.concreteDesignResults.isEmpty())
    }
}
