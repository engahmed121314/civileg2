// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

/**
 * Concrete and steel member design read the factored load envelope, not the unfactored base solve.
 * Beam: simply supported, L = 6 m, 250 x 600 mm concrete, DL = 10 kN/m, LL = 5 kN/m (positive = downward).
 */
class FrameDesignFromEnvelopeTest {

    private val nodes = listOf(
        FrameNode(1, 0.0, 0.0, SupportType.Pin),
        FrameNode(2, 6.0, 0.0, SupportType.Roller)
    )
    private val sec = ConcreteSectionProps(250.0, 600.0, 25.0, 400.0, 50.0)
    private val members = listOf(FrameMember(1, 1, 2, FrameMaterialType.Concrete, FrameMemberType.Beam, sec))
    private val loads = listOf(
        MemberLoad(1, MemberLoadType.UDL, 10.0, 0.0, "DL"),
        MemberLoad(1, MemberLoadType.UDL, 5.0, 0.0, "LL")
    )

    @Test
    fun concreteDesign_usesFactoredEnvelope() {
        // Base solve (D + L, unfactored): w = 15 kN/m, M = 15 x 36 / 8 = 67.5 kN.m, V = 15 x 6 / 2 = 45 kN.
        // ECP combination 1.4DL + 1.6LL: w = 1.4 x 10 + 1.6 x 5 = 22 kN/m,
        //   M = 22 x 36 / 8 = 99.0 kN.m, V = 22 x 6 / 2 = 66.0 kN.
        val r = FrameAnalysisEngine.solveFrame(nodes, members, emptyList(), loads, FrameAnalysisSettings())
        assertTrue(r.isSolved)

        val before = ConcreteFrameDesign.designAllConcreteMembers(members, r.memberEndForces, r.memberDiagrams, DesignCode.ECP).single()
        assertEquals(67.5, before.maxMoment, 0.3)
        assertEquals(45.0, before.maxShear, 0.3)
        assertFalse(before.forcesFromEnvelope)

        val after = ConcreteFrameDesign.designAllConcreteMembers(
            members, r.memberEndForces, r.memberDiagrams, DesignCode.ECP, r.loadEnvelopes
        ).single()
        assertEquals(99.0, after.maxMoment, 0.3)
        assertEquals(66.0, after.maxShear, 0.3)
        assertTrue(after.forcesFromEnvelope)
        assertTrue(after.governingMomentCombination.contains("3-1"))
        assertTrue(after.asRequired > before.asRequired)
    }

    @Test
    fun steelDesign_usesFactoredEnvelope() {
        val steelMembers = listOf(
            FrameMember(1, 1, 2, FrameMaterialType.Steel, FrameMemberType.Beam, null, "IPE 300")
        )
        val r = FrameAnalysisEngine.solveFrame(nodes, steelMembers, emptyList(), loads, FrameAnalysisSettings())
        assertTrue(r.isSolved)
        val after = SteelFrameDesign.designAllSteelMembers(
            steelMembers, r.memberEndForces, r.memberDiagrams, DesignCode.ECP, 355.0, r.loadEnvelopes
        ).single()
        // Same hand calc as the concrete case: M = 99.0 kN.m, V = 66.0 kN.
        assertEquals(99.0, after.maxMoment, 0.3)
        assertEquals(66.0, after.maxShear, 0.3)
        assertTrue(after.forcesFromEnvelope)
    }

    @Test
    fun envelope_carriesLargestEndMomentOverCombinations() {
        // Fixed-fixed beam, 1.4DL + 1.6LL: w = 22 kN/m, end moment = w L^2 / 12 = 22 x 36 / 12 = 66.0 kN.m.
        val fixed = listOf(
            FrameNode(1, 0.0, 0.0, SupportType.Fixed),
            FrameNode(2, 6.0, 0.0, SupportType.Fixed)
        )
        val r = FrameAnalysisEngine.solveFrame(fixed, members, emptyList(), loads, FrameAnalysisSettings())
        assertEquals(66.0, r.loadEnvelopes.single().maxEndMoment, 0.5)
    }

    @Test
    fun noCombination_fallsBackToBaseSolveAndSaysSo() {
        val r = FrameAnalysisEngine.solveFrame(
            nodes, members, emptyList(), loads, FrameAnalysisSettings(loadCombinations = emptyList())
        )
        val d = ConcreteFrameDesign.designAllConcreteMembers(
            members, r.memberEndForces, r.memberDiagrams, DesignCode.ECP, r.loadEnvelopes
        ).single()
        assertFalse(d.forcesFromEnvelope)
        assertTrue(d.warnings.any { it.contains("unfactored") })
    }
}
