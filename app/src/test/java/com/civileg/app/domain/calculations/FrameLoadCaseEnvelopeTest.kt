// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

/**
 * Load-case labels and the per-force governing combination of the load envelope.
 * Beam used below: simply supported, L = 6 m, positive load = downward.
 */
class FrameLoadCaseEnvelopeTest {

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

    @Test
    fun unknownLoadCase_isRejected_notFactoredAsDeadLoad() {
        // Before: "SDL" fell into the else branch and was scaled by the dead-load factor.
        // After: the solve fails and names the label.
        val loads = listOf(MemberLoad(1, MemberLoadType.UDL, 10.0, 0.0, "SDL"))
        val r = FrameAnalysisEngine.solveFrame(nodes, members, emptyList(), loads, FrameAnalysisSettings())
        assertFalse(r.isSolved)
        assertTrue(r.errorMessage!!.contains("SDL"))
    }

    @Test
    fun loadCaseLabel_isTrimmedAndCaseInsensitive() {
        // Combo: DL x0, LL x0, WL x2. One WL UDL of 10 kN/m on L = 6 m.
        // Hand calc: w = 2 x 10 = 20 kN/m; M = wL^2/8 = 20 x 36 / 8 = 90 kN.m; V = wL/2 = 60 kN.
        // Before: " wl " did not match "WL" and was scaled as dead load (factor 0 here, so no load at all).
        val settings = FrameAnalysisSettings(
            loadCombinations = listOf(LoadCombinationFrame("2WL", 0.0, 0.0, 2.0))
        )
        val loads = listOf(MemberLoad(1, MemberLoadType.UDL, 10.0, 0.0, " wl "))
        val r = FrameAnalysisEngine.solveFrame(nodes, members, emptyList(), loads, settings)
        assertTrue(r.isSolved)
        val env = r.loadEnvelopes.single()
        assertEquals(90.0, env.maxMoment, 0.3)
        assertEquals(60.0, env.maxShear, 0.3)
    }

    @Test
    fun governingCombination_isReportedPerForce() {
        // Combo A "A" uses DL only: UDL 10 kN/m on L = 6 m.
        //   M = 10 x 36 / 8 = 45 kN.m, V = 10 x 6 / 2 = 30 kN.
        // Combo B "B" uses WL only: point load 40 kN at 0.5 m from node 1 (a = 0.5, b = 5.5).
        //   M = P a b / L = 40 x 0.5 x 5.5 / 6 = 18.33 kN.m, V = P b / L = 40 x 5.5 / 6 = 36.67 kN.
        // Moment is governed by A (45 > 18.33), shear by B (36.67 > 30).
        val settings = FrameAnalysisSettings(
            loadCombinations = listOf(
                LoadCombinationFrame("A", 1.0, 0.0, 0.0),
                LoadCombinationFrame("B", 0.0, 0.0, 1.0)
            )
        )
        val loads = listOf(
            MemberLoad(1, MemberLoadType.UDL, 10.0, 0.0, "DL"),
            MemberLoad(1, MemberLoadType.PointLoad, 40.0, 0.5, "WL")
        )
        val r = FrameAnalysisEngine.solveFrame(nodes, members, emptyList(), loads, settings)
        assertTrue(r.isSolved)
        val env = r.loadEnvelopes.single()
        assertEquals(45.0, env.maxMoment, 0.3)
        assertEquals(36.67, env.maxShear, 0.3)
        assertEquals("A", env.governingMomentCombination)
        assertEquals("B", env.governingShearCombination)
        assertEquals("A", env.governingCombination) // kept equal to the moment one
    }
}
