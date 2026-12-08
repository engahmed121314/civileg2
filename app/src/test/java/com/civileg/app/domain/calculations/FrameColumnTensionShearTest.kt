package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A column whose largest shear acts on a combination that puts it in net tension. No code here implements the tension term
 * of the shear capacity, so the member carries the refusal and no capacity, on every code, not only ECP.
 */
class FrameColumnTensionShearTest {

    private val nodes = listOf(
        FrameNode(id = 0, x = 0.0, y = 0.0, support = SupportType.Fixed),
        FrameNode(id = 1, x = 0.0, y = 3.0, support = SupportType.Free)
    )

    private val member = FrameMember(
        id = 0, nodeI = 0, nodeJ = 1,
        materialType = FrameMaterialType.Concrete,
        memberType = FrameMemberType.Column,
        concreteSection = ConcreteSectionProps(width = 300.0, depth = 400.0, fcu = 30.0, fy = 420.0, cover = 40.0),
        name = "C1", outOfPlaneHeMm = 1400.0
    )

    private val slenderness = SlendernessClassifier.classifyStandalone(
        hoMm = 3000.0, heMm = 2100.0, tMm = 400.0, braced = true
    )

    private fun envelope(compressionShearKn: Double, tensionShearKn: Double): MemberForceEnvelope {
        val worst = maxOf(compressionShearKn, tensionShearKn)
        return MemberForceEnvelope(
            memberId = 0,
            maxMoment = 120.0, minMoment = -120.0,
            maxShear = worst, minShear = -worst,
            maxAxial = 150.0, minAxial = -300.0, governingCombination = "C1",
            endForceSets = listOf(
                ConcurrentEndForces("C1", false, momentKnM = 120.0, axialKn = -300.0, shearKn = compressionShearKn),
                ConcurrentEndForces("C1", true, momentKnM = 90.0, axialKn = -300.0, shearKn = compressionShearKn),
                ConcurrentEndForces("T1", false, momentKnM = 60.0, axialKn = 150.0, shearKn = tensionShearKn),
                ConcurrentEndForces("T1", true, momentKnM = 40.0, axialKn = 150.0, shearKn = tensionShearKn)
            )
        )
    }

    private fun design(code: DesignCode, compressionShearKn: Double, tensionShearKn: Double): FrameColumnDesign =
        FrameColumnDesigner.design(
            member, nodes, envelope(compressionShearKn, tensionShearKn), slenderness, code,
            ColumnBracing.Braced, ColumnBracing.Braced
        )!!

    private val codes = listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)

    @Test
    fun `every code refuses a shear that acts on a net-tension pair`() {
        for (code in codes) {
            val d = design(code, compressionShearKn = 25.0, tensionShearKn = 85.0)
            assertFalse("$code gave a pass with its largest shear on a tension pair", d.isSafe)
            assertFalse("$code computed a shear capacity on a tension pair", d.shearComputed)
            assertEquals("$code reported a shear capacity on a tension pair", 0.0, d.shearCapacityKn, 1e-9)
            assertTrue(
                "$code does not name the tension pair and its tension value: ${d.warnings}",
                d.warnings.any { it.contains("T1") && it.contains("tension") && it.contains("150.0") }
            )
        }
    }

    @Test
    fun `a shear on the compression pair is still designed`() {
        for (code in codes) {
            val d = design(code, compressionShearKn = 85.0, tensionShearKn = 25.0)
            assertTrue("$code did not assess the shear on the compression pair", d.shearComputed)
            assertTrue("$code reported no shear capacity", d.shearCapacityKn > 0.0)
        }
    }
}
