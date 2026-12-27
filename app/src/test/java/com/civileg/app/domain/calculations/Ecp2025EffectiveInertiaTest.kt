// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameAnalysisSettings
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.SupportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * ECP 203-2025 clause 1-6 sets the effective inertia used in the structural analysis: beams 0.50 Ig,
 * flat slabs 0.25 Ig, columns 0.70 Ig without cracks and 0.50 Ig with cracks, shear walls 0.70 Ig and
 * 0.35 Ig. ACI 318 §6.6.3.1.1 gives beams 0.35 Ig, so the selected code must change the value.
 */
class Ecp2025EffectiveInertiaTest {

    private val nodes = listOf(
        FrameNode(1, 0.0, 0.0, SupportType.Fixed),
        FrameNode(2, 6.0, 0.0, SupportType.Fixed)
    )

    private fun beamMember() = FrameMember(
        id = 1,
        nodeI = 1,
        nodeJ = 2,
        materialType = FrameMaterialType.Concrete,
        memberType = FrameMemberType.Beam,
        concreteSection = ConcreteSectionProps(300.0, 500.0, 30.0, 400.0, 50.0)
    )

    @Test
    fun `an ECP beam takes half of the gross inertia`() {
        val ecp = FrameAnalysisEngine.getMemberStiffnessProps(
            beamMember(), nodes, FrameAnalysisSettings(designCode = DesignCode.ECP)
        )!!
        assertEquals(0.50, ecp.I / ecp.Ig, 1e-9)
    }

    @Test
    fun `the selected code changes the inertia`() {
        val ecp = FrameAnalysisEngine.getMemberStiffnessProps(
            beamMember(), nodes, FrameAnalysisSettings(designCode = DesignCode.ECP)
        )!!
        val aci = FrameAnalysisEngine.getMemberStiffnessProps(
            beamMember(), nodes, FrameAnalysisSettings(designCode = DesignCode.ACI)
        )!!
        assertTrue("ECP and ACI return the same I (${ecp.I})", abs(ecp.I - aci.I) > 1e-12)
    }
}
