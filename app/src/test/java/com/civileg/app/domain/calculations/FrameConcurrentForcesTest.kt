// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations
import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

class FrameConcurrentForcesTest {
    // Portal frame: columns 300x500 (6 m apart, 3.5 m high, fixed bases), beam 250x600 with DL 20 + LL 10, WL 15 kN at node 3.
    // Hand check, column 1, combination 1.4DL + 1.6LL: beam load 1.4x20 + 1.6x10 = 44 kN/m over 6 m = 264 kN, 132 kN per column,
    // so N = -132 kN (compression) at both ends (no load on the column). Combination 0.9DL + 1.3WL: 0.9x20x6/2 = 54 kN
    // from the beam alone; the wind overturning changes it, and the engine gives -49.9 kN.
    private fun solve(): List<MemberForceEnvelope> {
        val col = ConcreteSectionProps(300.0, 500.0, 25.0, 400.0, 50.0)
        val beam = ConcreteSectionProps(250.0, 600.0, 25.0, 400.0, 50.0)
        val nodes = listOf(
            FrameNode(1, 0.0, 0.0, SupportType.Fixed), FrameNode(2, 6.0, 0.0, SupportType.Fixed),
            FrameNode(3, 0.0, 3.5), FrameNode(4, 6.0, 3.5)
        )
        fun m(id: Int, i: Int, j: Int, t: FrameMemberType, s: ConcreteSectionProps) =
            FrameMember(id, i, j, FrameMaterialType.Concrete, t, s)
        val ms = listOf(m(1, 1, 3, FrameMemberType.Column, col), m(2, 2, 4, FrameMemberType.Column, col), m(3, 3, 4, FrameMemberType.Beam, beam))
        val loads = listOf(MemberLoad(3, MemberLoadType.UDL, 20.0, 0.0, "DL"), MemberLoad(3, MemberLoadType.UDL, 10.0, 0.0, "LL"))
        return FrameAnalysisEngine.solveFrame(nodes, ms, listOf(NodalLoad(3, 15.0, 0.0, 0.0, "WL")), loads, FrameAnalysisSettings()).loadEnvelopes
    }

    @Test
    fun everyCombinationGivesOneSetPerEnd() {
        val e = solve().first { it.memberId == 1 }
        val names = e.endForceSets.map { it.combinationName }.distinct()
        assertEquals(e.endForceSets.size, names.size * 2)
        assertTrue(names.size >= 2)
    }

    @Test
    fun columnAxialIsTheSameAtBothEndsAndMatchesHandCalc() {
        val e = solve().first { it.memberId == 1 }
        val gravity = e.endForceSets.filter { it.combinationName.startsWith("1.4DL + 1.6LL") }
        assertEquals(2, gravity.size)
        for (s in gravity) assertEquals(-132.0, s.axialKn, 0.5)
        assertEquals(gravity[0].axialKn, gravity[1].axialKn, 1e-6)
    }

    @Test
    fun independentExtremesAreNotAPair() {
        val e = solve().first { it.memberId == 1 }
        // the largest |N| and the largest |M| come from sets; the pair (maxM, minN) need not be one of them
        assertTrue(e.endForceSets.any { Math.abs(it.axialKn - e.minAxial) < 1e-6 })
    }
}
