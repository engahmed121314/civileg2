// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.MemberEndForces
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Frame beam stirrups: the yield the design may use, per code family.
 *
 * ACI and SBC cap the stirrup yield at 420 MPa (SBC 304-CR-18 Table 20.2.2.4a) and take their safety
 * from phi = 0.75 on both Vc and Vs (Table 21.2.1 row (b) Shear). ECP caps at 420 and then divides by
 * gamma_s = 1.15, and applies no phi. The two are not the same expression with a different cap, so raising the
 * entered yield above 420 must change nothing under ACI or SBC, and ECP must keep its /1.15.
 */
class ConcreteFrameStirrupFyCapTest {

    private fun member(fy: Double) = FrameMember(
        id = 1, nodeI = 1, nodeJ = 2,
        materialType = FrameMaterialType.Concrete,
        memberType = FrameMemberType.Beam,
        concreteSection = ConcreteSectionProps(width = 250.0, depth = 500.0, fcu = 25.0, fy = fy, cover = 50.0),
        name = "B1"
    )

    private fun design(fy: Double, code: DesignCode) = ConcreteFrameDesign.designSingleMember(
        member(fy),
        MemberEndForces(memberId = 1, mi_z = 150.0, mj_z = -120.0, fi_x = 0.0, fi_y = 200.0),
        null,
        code
    )

    @Test
    fun aciStirrups_doNotCreditYieldAbove420() {
        val at420 = design(420.0, DesignCode.ACI)
        val at500 = design(500.0, DesignCode.ACI)
        assertEquals(2, at420.stirrupLegs)
        assertEquals("ACI spacing must not depend on yield above 420 MPa", at420.stirrupSpacing, at500.stirrupSpacing, 1e-9)
    }

    @Test
    fun sbcStirrups_doNotCreditYieldAbove420() {
        val at420 = design(420.0, DesignCode.SBC)
        val at500 = design(500.0, DesignCode.SBC)
        assertEquals("SBC spacing must not depend on yield above 420 MPa", at420.stirrupSpacing, at500.stirrupSpacing, 1e-9)
    }

    @Test
    fun ecpStirrups_keepTheirMaterialFactor() {
        // ECP: no phi, concrete share 0.12 sqrt(fcu/1.5) b d, and the steel at fy/gamma_s with gamma_s = 1.15.
        // b 250, h 500 -> d = 500 - 50 - 10 = 440, 2 legs of 8 mm, Vu = 200 kN.
        val d = 440.0
        val b = 250.0
        val fcu = 25.0
        val vu = 200.0
        val asv = 2 * PI * 8.0 * 8.0 / 4.0
        val vc = 0.12 * sqrt(fcu / 1.5) * b * d / 1000.0
        val expected = asv * (400.0 / 1.15) * d / (vu - vc) / 1000.0

        val r = design(400.0, DesignCode.ECP)
        assertEquals(2, r.stirrupLegs)
        assertEquals(expected, r.stirrupSpacing, 0.05)
    }
}
