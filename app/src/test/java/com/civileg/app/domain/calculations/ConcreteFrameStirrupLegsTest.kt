package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.MemberEndForces
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Frame beams: stirrup legs under ECP 203-2025 §4-2-2-1-6 (ب), printed p.4-23.
 * b >= 400 mm or b > h -> at least 4 legs, leg spacing <= 250 mm; ACI/SBC keep 2.
 * Common data: fcu = 25, fy = 400, cover 50 -> d = h - 50 - 10 = h - 60, Ø8 stirrups,
 * qcu = 0.24·√(25/1.5) = 0.9798 MPa, Vc = qcu·b·d/1000, s = Asv·(fy/1.15)·d/(Vu - Vc)/1000.
 * Legs = max(4, ceil((b - 2·50)/250) + 1) on the ECP wide-beam branch.
 */
class ConcreteFrameStirrupLegsTest {

    private fun member(b: Double, h: Double) = FrameMember(
        id = 1, nodeI = 1, nodeJ = 2,
        materialType = FrameMaterialType.Concrete,
        memberType = FrameMemberType.Beam,
        concreteSection = ConcreteSectionProps(width = b, depth = h, fcu = 25.0, fy = 400.0, cover = 50.0),
        name = "B1"
    )

    private fun forces(vu: Double) = MemberEndForces(memberId = 1, mi_z = 150.0, mj_z = -120.0, fi_y = vu)

    private fun design(b: Double, h: Double, vu: Double, code: DesignCode) =
        ConcreteFrameDesign.designSingleMember(member(b, h), forces(vu), null, code)

    @Test
    fun `wide beam b500 h700 takes 4 legs under ECP`() {
        // b = 500 >= 400. d = 640. Vc = 0.9798·500·640/1000 = 313.5 kN. Vu = 500 -> Vs = 186.5 kN.
        // inner = 500 - 100 = 400 -> ceil(400/250) + 1 = 3 -> max(4, 3) = 4 legs.
        // Asv = 4·π·8²/4 = 201.06 mm². s = 201.06·(400/1.15)·640/186.465/1000 = 240.0 mm (< min(d, 400) = 400).
        // With the old 2 legs s would have been 120.0 mm, so the shear steel was doubled-up by half.
        val r = design(500.0, 700.0, 500.0, DesignCode.ECP)
        assertEquals(4, r.stirrupLegs)
        assertEquals(240.0, r.stirrupSpacing, 0.5)
    }

    @Test
    fun `wide shallow beam b350 h300 takes 4 legs because b exceeds h`() {
        // b = 350 < 400 but b > h = 300. d = 240. Vc = 0.9798·350·240/1000 = 82.3 kN. Vu = 200 -> Vs = 117.7 kN.
        // inner = 250 -> ceil(250/250) + 1 = 2 -> max(4, 2) = 4 legs.
        // Asv = 201.06 mm². s = 201.06·(400/1.15)·240/117.697/1000 = 142.6 mm (clamp range 75..240).
        val r = design(350.0, 300.0, 200.0, DesignCode.ECP)
        assertEquals(4, r.stirrupLegs)
        assertEquals(142.6, r.stirrupSpacing, 0.5)
    }

    @Test
    fun `deep narrow beam b250 h500 stays at 2 legs under ECP`() {
        // b = 250 < 400 and b < h = 500 -> 2 legs. d = 440. Vc = 107.8 kN. Vu = 200 -> Vs = 92.2 kN.
        // Asv = 2·π·8²/4 = 100.53 mm². s = 100.53·(400/1.15)·440/92.222/1000 = 166.8 mm.
        val r = design(250.0, 500.0, 200.0, DesignCode.ECP)
        assertEquals(2, r.stirrupLegs)
        assertEquals(166.8, r.stirrupSpacing, 0.5)
    }

    @Test
    fun `b equal to h is not wider than deep and stays at 2 legs`() {
        // b = h = 300: b < 400 and b > h is false -> 2 legs. d = 240. Vc = 70.5 kN, Vu = 150 -> Vs = 79.455 kN.
        // s = 100.53·(400/1.15)·240/79.455/1000 = 105.6 mm.
        val r = design(300.0, 300.0, 150.0, DesignCode.ECP)
        assertEquals(2, r.stirrupLegs)
        assertEquals(105.6, r.stirrupSpacing, 0.5)
    }

    @Test
    fun `ACI and SBC keep 2 legs for the same wide beam`() {
        // No equivalent item in ACI 318 / SBC 304: b500 h700 stays at 2 legs in both lanes.
        assertEquals(2, design(500.0, 700.0, 500.0, DesignCode.ACI).stirrupLegs)
        assertEquals(2, design(500.0, 700.0, 500.0, DesignCode.SBC).stirrupLegs)
    }
}
