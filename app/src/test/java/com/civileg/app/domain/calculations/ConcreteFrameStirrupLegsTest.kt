package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.MemberEndForces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Frame beams: stirrup legs under ECP 203-2025 §4-2-2-1-6 (ب), printed p.4-23.
 * b >= 400 mm or b > h -> at least 4 legs, leg spacing <= 250 mm; ACI/SBC keep 2.
 * Common data: fcu = 25, fy = 400, cover 50 -> d = h - 50 - 10 = h - 60, Ø8 stirrups,
 * √(fcu/1.5) = 4.0825. Concrete share with stirrups 0.12·4.0825 = 0.4899 MPa (Eq 4-30), so
 * Vc = 0.4899·b·d/1000; s = Asv·(fy/1.15)·d/(Vu - Vc)/1000 (Eq 4-33/4-34), s capped at 200 mm (item (و)).
 * Legs = max(4, ceil((b - 2·50)/250) + 1) on the ECP wide-beam branch.
 */
class ConcreteFrameStirrupLegsTest {

    private fun member(b: Double, h: Double, fy: Double = 400.0) = FrameMember(
        id = 1, nodeI = 1, nodeJ = 2,
        materialType = FrameMaterialType.Concrete,
        memberType = FrameMemberType.Beam,
        concreteSection = ConcreteSectionProps(width = b, depth = h, fcu = 25.0, fy = fy, cover = 50.0),
        name = "B1"
    )

    private fun forces(vu: Double, axial: Double = 0.0) =
        MemberEndForces(memberId = 1, mi_z = 150.0, mj_z = -120.0, fi_x = axial, fi_y = vu)

    private fun design(b: Double, h: Double, vu: Double, code: DesignCode, axial: Double = 0.0, fy: Double = 400.0) =
        ConcreteFrameDesign.designSingleMember(member(b, h, fy), forces(vu, axial), null, code)

    @Test
    fun `wide beam b500 h700 takes 4 legs under ECP`() {
        // b = 500 >= 400. d = 640. Vc = 0.4899·500·640/1000 = 156.8 kN. Vu = 600 -> Vs = 443.2 kN.
        // inner = 500 - 100 = 400 -> ceil(400/250) + 1 = 3 -> max(4, 3) = 4 legs.
        // Asv = 4·π·8²/4 = 201.06 mm². s = 201.06·(400/1.15)·640/443.233/1000 = 101.0 mm (cap 200 not reached).
        // With 2 legs s would be 50.5 mm, below the 75 mm floor, so the 4 legs also make the section buildable.
        val r = design(500.0, 700.0, 600.0, DesignCode.ECP)
        assertEquals(4, r.stirrupLegs)
        assertEquals(101.0, r.stirrupSpacing, 0.5)
    }

    @Test
    fun `wide shallow beam b350 h300 takes 4 legs because b exceeds h`() {
        // b = 350 < 400 but b > h = 300. d = 240. Vc = 0.4899·350·240/1000 = 41.15 kN. Vu = 200 -> Vs = 158.85 kN.
        // inner = 250 -> ceil(250/250) + 1 = 2 -> max(4, 2) = 4 legs.
        // Asv = 201.06 mm². s = 201.06·(400/1.15)·240/158.849/1000 = 105.7 mm (clamp range 75..200).
        val r = design(350.0, 300.0, 200.0, DesignCode.ECP)
        assertEquals(4, r.stirrupLegs)
        assertEquals(105.7, r.stirrupSpacing, 0.5)
    }

    @Test
    fun `deep narrow beam b250 h500 stays at 2 legs under ECP`() {
        // b = 250 < 400 and b < h = 500 -> 2 legs. d = 440. Vc = 0.4899·250·440/1000 = 53.89 kN. Vu = 200 -> Vs = 146.11 kN.
        // Asv = 2·π·8²/4 = 100.53 mm². s = 100.53·(400/1.15)·440/146.111/1000 = 105.3 mm.
        val r = design(250.0, 500.0, 200.0, DesignCode.ECP)
        assertEquals(2, r.stirrupLegs)
        assertEquals(105.3, r.stirrupSpacing, 0.5)
    }

    @Test
    fun `b equal to h is not wider than deep and stays at 2 legs`() {
        // b = h = 300: b < 400 and b > h is false -> 2 legs. d = 240. Vc = 0.4899·300·240/1000 = 35.27 kN.
        // Vu = 130 -> Vs = 94.727 kN. s = 100.53·(400/1.15)·240/94.727/1000 = 88.6 mm.
        val r = design(300.0, 300.0, 130.0, DesignCode.ECP)
        assertEquals(2, r.stirrupLegs)
        assertEquals(88.6, r.stirrupSpacing, 0.5)
    }

    @Test
    fun `ACI and SBC keep 2 legs for the same wide beam`() {
        // No equivalent item in ACI 318 / SBC 304: b500 h700 stays at 2 legs in both lanes.
        assertEquals(2, design(500.0, 700.0, 600.0, DesignCode.ACI).stirrupLegs)
        assertEquals(2, design(500.0, 700.0, 600.0, DesignCode.SBC).stirrupLegs)
    }

    // ── Patch A: ECP shear numbers ──

    @Test
    fun `ECP shear between 0_16 and 0_24 sqrt gets stirrups, spacing capped at 200`() {
        // b250 h500, d = 440, Vu = 100 kN. qcu(uncracked) = 0.16·4.0825 = 0.6532 MPa -> 0.6532·250·440/1000 = 71.85 kN < 100,
        // so stirrups are designed. (The old 0.24 value gave 107.8 kN and treated 100 kN as minimum steel only.)
        // Vc(with stirrups) = 53.89 kN, Vs = 46.11 kN, s = 100.53·(400/1.15)·440/46.111/1000 = 333.7 mm -> capped at 200 mm (item (و)).
        // Capacity = 53.89 + 100.53·(400/1.15)·440/200/1000 = 53.89 + 76.93 = 130.8 kN.
        val r = design(250.0, 500.0, 100.0, DesignCode.ECP)
        assertEquals(200.0, r.stirrupSpacing, 0.01)
        assertEquals(130.8, r.vuCapacity, 0.2)
    }

    @Test
    fun `axial force no longer changes the shear design`() {
        // Previously Nu = 10 kN gave Vc x1.25 (ratio 10/(6·250·440·25/1e6) = 0.606, capped at 0.25): s 235.7 mm instead of 105.3 mm.
        // Now the same Vu = 200 kN on b250 h500 gives s = 105.3 mm with or without Nu (hand calc in the deep narrow test).
        val without = design(250.0, 500.0, 200.0, DesignCode.ECP)
        val with = design(250.0, 500.0, 200.0, DesignCode.ECP, axial = 10.0)
        assertEquals(without.stirrupSpacing, with.stirrupSpacing, 1e-9)
    }

    @Test
    fun `ECP stirrup steel strength is capped at fy 420`() {
        // item (هـ): fy above 420 is taken as 420. b250 h500, Vu = 200, fy = 500 -> fyd = 420/1.15 = 365.2.
        // s = 100.53·365.2·440/146.111/1000 = 110.6 mm (with 500/1.15 it would be 131.6 mm).
        val r = design(250.0, 500.0, 200.0, DesignCode.ECP, fy = 500.0)
        assertEquals(110.6, r.stirrupSpacing, 0.5)
    }

    // ── Patch B: qu,max (Eq 4-27) ──

    @Test
    fun `ECP section too small for its shear is flagged instead of passing on closer stirrups`() {
        // b350 h300, d = 240, fcu 25: qu,max = min(0.70·4.0825, 4.4) = 2.858 MPa (Eq 4-27) -> Vmax = 2.858·350·240/1000 = 240.1 kN.
        // Vu = 250 kN -> qu = 250000/(350·240) = 2.976 MPa > 2.858. 4 legs (b > h), Vc = 41.15 kN,
        // s = 201.06·(400/1.15)·240/(250 - 41.15)/1000 = 80.4 mm, so the stirrups alone would carry 250 kN (utilization 1.00).
        // With the section limit the capacity is 240.1 kN, utilization = 250/240.1 = 1.041, and a warning cites Eq 4-27.
        val r = design(350.0, 300.0, 250.0, DesignCode.ECP)
        assertEquals(240.1, r.vuCapacity, 0.2)
        assertEquals(1.041, r.shearUtilization, 0.002)
        assertTrue(r.warnings.any { it.contains("4-27") })
    }

    @Test
    fun `no qu max warning when the section is large enough`() {
        // b250 h500, Vu = 200 kN: qu = 200000/(250·440) = 1.818 MPa < 2.858 MPa.
        val r = design(250.0, 500.0, 200.0, DesignCode.ECP)
        assertTrue(r.warnings.none { it.contains("4-27") })
    }

    @Test
    fun `stirrups the design set are not marked nominal and minimum detailing is`() {
        // b250 h500, d = 440: Vc alone = 0.16 x 4.0825 x 250 x 440 / 1000 = 71.85 kN.
        // Vu = 200 is above it, so shear sets the stirrups (spacing 105.3 mm, as in the test above): not nominal.
        assertEquals(false, design(250.0, 500.0, 200.0, DesignCode.ECP).stirrupsNominal)
        // Vu = 30 is below 71.85 kN: the code's minimum detailing, Ø8 at min(d/2 = 220, 200) = 200 mm, marked nominal.
        val minimum = design(250.0, 500.0, 30.0, DesignCode.ECP)
        assertEquals(true, minimum.stirrupsNominal)
        assertEquals(8.0, minimum.stirrupDia, 1e-9)
        assertEquals(200.0, minimum.stirrupSpacing, 1e-9)
        // No shear at all: nothing is designed (dia 0, spacing 0) and the result says the stirrups are nominal.
        val none = design(250.0, 500.0, 0.0, DesignCode.ECP)
        assertEquals(true, none.stirrupsNominal)
        assertEquals(0.0, none.stirrupSpacing, 1e-9)
    }
}
