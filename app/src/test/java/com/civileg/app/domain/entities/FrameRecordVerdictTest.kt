// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.entities

import com.civileg.app.db.Design
import com.civileg.app.db.DesignAssessment
import com.civileg.app.db.DesignType
import com.civileg.app.db.assessment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A saved frame record used to store isSafe = true with the note that a frame has no single flag, so every stored frame
 * read as safe whatever its members computed. The verdict is now derived from the members, and an unassessed member
 * leaves the record without a verdict instead of green.
 */
class FrameRecordVerdictTest {

    private fun concrete(id: Int, safe: Boolean, column: FrameColumnDesign? = null) = ConcreteMemberDesignResult(
        memberId = id,
        memberName = "M$id",
        memberType = if (column != null) FrameMemberType.Column else FrameMemberType.Beam,
        section = ConcreteSectionProps(300.0, 500.0, 30.0, 420.0, 50.0),
        maxMoment = 10.0,
        maxShear = 5.0,
        axialForce = 0.0,
        momentUtilization = 0.5,
        shearUtilization = 0.4,
        column = column,
        isSafe = safe
    )

    private fun steel(id: Int, safe: Boolean, util: Double) = SteelMemberDesignResult(
        memberId = id,
        memberName = "S$id",
        memberType = FrameMemberType.Beam,
        selectedSection = "IPE 300",
        sectionIx = 1.0, sectionSx = 1.0, sectionZx = 1.0, sectionArea = 1.0, sectionWeight = 1.0,
        maxMoment = 1.0, maxShear = 1.0, axialForce = 1.0,
        flexuralCapacity = 1.0, shearCapacity = 1.0, axialCapacity = 1.0,
        flexuralUtilization = util, shearUtilization = util, axialUtilization = util, combinedUtilization = util,
        isSafe = safe
    )

    @Test
    fun `a record with no member design has no verdict`() {
        assertEquals(FrameVerdict.NOT_ASSESSED, FrameAnalysisResult().frameVerdict())
        assertEquals(null, FrameAnalysisResult().maxMemberUtilization())
    }

    @Test
    fun `every member assessed and safe is the only way to safe`() {
        val r = FrameAnalysisResult(concreteDesignResults = listOf(concrete(1, true), concrete(2, true)))
        assertEquals(FrameVerdict.SAFE, r.frameVerdict())
    }

    @Test
    fun `one unsafe member makes the record unsafe`() {
        val r = FrameAnalysisResult(
            concreteDesignResults = listOf(concrete(1, true), concrete(2, false)),
            steelDesignResults = listOf(steel(3, true, 0.9))
        )
        assertEquals(FrameVerdict.UNSAFE, r.frameVerdict())
    }

    @Test
    fun `an unassessed column leaves the record without a verdict, not safe`() {
        val unassessed = FrameColumnDesign(memberId = 2, assessed = false, reason = "no beam at the end")
        val r = FrameAnalysisResult(concreteDesignResults = listOf(concrete(1, true), concrete(2, false, unassessed)))
        assertEquals(FrameVerdict.NOT_ASSESSED, r.frameVerdict())
    }

    @Test
    fun `a saved frame separates a missing minor axis from a proven in plane failure`() {
        val missingAxis = FrameColumnDesign(memberId = 2, assessed = true, pmUtilization = 0.6)
        fun savedVerdict(col: FrameColumnDesign) = FrameAnalysisResult(
            concreteDesignResults = listOf(concrete(1, true), concrete(2, false, col))
        ).frameVerdict()
        assertEquals(FrameVerdict.NOT_ASSESSED, savedVerdict(missingAxis))
        assertEquals(FrameVerdict.UNSAFE, savedVerdict(missingAxis.copy(confirmedInPlaneFailure = true)))
    }

    @Test
    fun `the stored utilization is the largest member reported, never a placeholder`() {
        val col = FrameColumnDesign(memberId = 2, assessed = true, outOfPlaneEvaluated = true, isSafe = true, pmUtilization = 1.2, axialUtilization = 0.4, shearUtilization = 0.3)
        val r = FrameAnalysisResult(
            concreteDesignResults = listOf(concrete(1, true), concrete(2, true, col)),
            steelDesignResults = listOf(steel(3, true, 0.85))
        )
        assertEquals(1.2, r.maxMemberUtilization()!!, 1e-9)
        assertTrue(r.frameVerdict() == FrameVerdict.SAFE)
    }

    // ── The stored key is read back, including for rows that predate it ─────────────────────────────────────────

    private fun saved(inputData: String, isSafe: Boolean = true) = Design(
        projectId = 1L, type = DesignType.FRAME_ANALYSIS, name = "Portal",
        inputData = inputData, results = "{}", isSafe = isSafe, codeUsed = "Saudi Code SBC 304"
    )

    @Test
    fun `a record saved before the verdict key reads INCOMPLETE, never a pass and never an exception`() {
        // Every frame row written before this change has no "verdict" key and carries isSafe = true from the old
        // hard-coded value. Neither may be read as a pass.
        val legacy = saved("""{"schemaVersion":2,"nodes":"[]","steelFy":355.0}""")
        assertEquals(DesignAssessment.INCOMPLETE, legacy.assessment())
        val broken = saved("not json at all")
        assertEquals(DesignAssessment.INCOMPLETE, broken.assessment())
        val empty = saved("{}")
        assertEquals(DesignAssessment.INCOMPLETE, empty.assessment())
    }

    @Test
    fun `the stored verdict is what the reading surface sees`() {
        assertEquals(DesignAssessment.PASS, saved("""{"verdict":"SAFE"}""").assessment())
        assertEquals(DesignAssessment.FAIL, saved("""{"verdict":"UNSAFE"}""").assessment())
        assertEquals(DesignAssessment.INCOMPLETE, saved("""{"verdict":"NOT_ASSESSED"}""", isSafe = false).assessment())
        // A row that claims isSafe = true without a verdict key is still not a pass: the boolean is a projection of the
        // verdict, never the verdict itself.
        assertEquals(DesignAssessment.INCOMPLETE, saved("""{"steelFy":355.0}""", isSafe = true).assessment())
    }
}
