// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations
import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

class FrameLocalEndForcesTest {
    // Fixed-base portal, columns 300x500 3.5 m, beam 250x600 6 m with DL 20 kN/m (unfactored, no combinations).
    // By symmetry of vertical load each column carries 20 x 6 / 2 = 60 kN of axial compression. The end forces of a
    // column must show that as its LOCAL axial force, and the global components must keep the vertical force.
    @Test
    fun verticalColumnLocalAxialIsTheVerticalForce() {
        val col = ConcreteSectionProps(300.0, 500.0, 25.0, 400.0, 50.0)
        val beam = ConcreteSectionProps(250.0, 600.0, 25.0, 400.0, 50.0)
        val nodes = listOf(
            FrameNode(1, 0.0, 0.0, SupportType.Fixed), FrameNode(2, 6.0, 0.0, SupportType.Fixed),
            FrameNode(3, 0.0, 3.5), FrameNode(4, 6.0, 3.5)
        )
        fun m(id: Int, i: Int, j: Int, t: FrameMemberType, s: ConcreteSectionProps) =
            FrameMember(id, i, j, FrameMaterialType.Concrete, t, s)
        val ms = listOf(m(1, 1, 3, FrameMemberType.Column, col), m(2, 2, 4, FrameMemberType.Column, col), m(3, 3, 4, FrameMemberType.Beam, beam))
        val r = FrameAnalysisEngine.solveFrame(nodes, ms, emptyList(), listOf(MemberLoad(3, MemberLoadType.UDL, 20.0, 0.0, "DL")), FrameAnalysisSettings(loadCombinations = emptyList()))
        val c = r.memberEndForces.first { it.memberId == 1 }
        assertEquals(60.0, Math.abs(c.fi_x), 0.5)   // local axial
        assertEquals(60.0, Math.abs(c.gi_y), 0.5)   // vertical on global axes
        assertEquals(Math.abs(c.gi_y), Math.abs(c.fi_x), 1e-6)
        assertEquals(Math.abs(c.gi_x), Math.abs(c.fi_y), 1e-6)
    }
}
