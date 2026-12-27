// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.MemberEndForces
import com.civileg.app.domain.entities.MemberForceEnvelope
import org.junit.Assert.assertNotNull
import com.civileg.app.utils.SteelTables
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SteelFrameDesignTest {

    private fun steelMember(
        section: String?,
        type: FrameMemberType = FrameMemberType.Beam,
        klMm: Double? = null
    ) = FrameMember(
        id = 1,
        nodeI = 1,
        nodeJ = 2,
        materialType = FrameMaterialType.Steel,
        memberType = type,
        steelSectionName = section,
        outOfPlaneHeMm = klMm
    )

    private fun lightestSectionName(): String =
        SteelTables.getAllSections().minByOrNull { it.weight }!!.name

    @Test
    fun manualSectionIsUsedInsteadOfOptimization() {
        val result = SteelFrameDesign.designSingleMember(
            steelMember("IPE 400"), null, null, DesignCode.ECP, 355.0
        )

        assertEquals("IPE 400", result.selectedSection)
        assertTrue(result.isSafe)
        assertTrue(result.codeNotes.any { it.contains("IPE 400") })
    }

    @Test
    fun manualSectionNameIsTrimmedAndCaseInsensitive() {
        val result = SteelFrameDesign.designSingleMember(
            steelMember("  ipe 360  "), null, null, DesignCode.ECP, 355.0
        )

        assertEquals("IPE 360", result.selectedSection)
    }

    @Test
    fun autoSectionSelectsTheLightestSection() {
        val result = SteelFrameDesign.designSingleMember(
            steelMember(SteelFrameDesign.AUTO_SECTION), null, null, DesignCode.ECP, 355.0
        )

        assertEquals(lightestSectionName(), result.selectedSection)
    }

    @Test
    fun nullSectionSelectsTheLightestSection() {
        val result = SteelFrameDesign.designSingleMember(
            steelMember(null), null, null, DesignCode.ECP, 355.0
        )

        assertEquals(lightestSectionName(), result.selectedSection)
    }

    @Test
    fun missingSectionFallsBackToAutomaticSelection() {
        val result = SteelFrameDesign.designSingleMember(
            steelMember("IPE 9999"), null, null, DesignCode.ECP, 355.0
        )

        assertEquals(lightestSectionName(), result.selectedSection)
        assertTrue(result.warnings.any { it.contains("غير موجود") })
    }

    @Test
    fun unsafeManualSectionIsKeptAndReported() {
        val result = SteelFrameDesign.designSingleMember(
            steelMember("IPE 80"),
            MemberEndForces(memberId = 1, mi_z = 5000.0),
            null,
            DesignCode.ECP,
            355.0
        )

        assertEquals("IPE 80", result.selectedSection)
        assertFalse(result.isSafe)
        assertTrue(result.warnings.any { it.contains("محدد") })
    }

    // ── The type decides the check set ────────────────────────────────────────────────────────────────────────────
    //
    // The route used one check set for every steel member and a buckling length hardcoded to 3 m. A column was credited
    // the buckling strength of a 3 m member whatever its real length, a brace in tension was checked as if compressed,
    // and the section search used a squash capacity while the verdict used the buckling curve.

    private fun envelope(axialKn: Double, momentKnM: Double = 0.0) = MemberForceEnvelope(
        memberId = 1,
        maxMoment = momentKnM, minMoment = 0.0,
        maxShear = 0.0, minShear = 0.0,
        maxAxial = axialKn, minAxial = axialKn,
        governingCombination = "1.4DL + 1.6LL",
        endForceSets = emptyList()
    )

    @Test
    fun `a steel column with no declared buckling length is not assessed`() {
        val r = SteelFrameDesign.designSingleMember(
            steelMember("IPE 400", FrameMemberType.Column), null, null, DesignCode.ECP, 355.0
        )
        assertFalse("no length, no compression check, no verdict", r.assessed)
        assertFalse(r.isSafe)
        assertTrue("the reason names the missing input: '${r.reason}'", r.reason.contains("buckling length"))
        assertEquals("NOT ASSESSED", SteelVerdictText.label(r.assessed, r.isSafe))
    }

    @Test
    fun `a steel column is checked in buckling at its own declared length, not at 3 m`() {
        // IPE 400: A = 84.5 cm2, rz = 3.95 cm. KL = 6000 mm gives lambda = 6000 / 39.5 = 151.9,
        // Fe = pi^2 x 200000 / 151.9^2 = 85.55 MPa, lambda_c = sqrt(355 / 85.55) = 2.037 > 1.5 so Fcr = 0.877 Fe
        // = 75.03 MPa, and phi Pn = 0.80 x 75.03 x 8450 / 1000 = 507.2 kN. A squash check gives 0.80 x 355 x 8450 /
        // 1000 = 2399 kN, which is the number the old route used to pick the section.
        val r = SteelFrameDesign.designSingleMember(
            steelMember("IPE 400", FrameMemberType.Column, klMm = 6000.0),
            null, null, DesignCode.ECP, 355.0,
            envelope(axialKn = -1200.0)
        )
        assertTrue(r.assessed)
        assertEquals(6000.0, r.klMm, 1e-9)
        assertEquals("phi Pn at KL = 6000 mm", 507.2, r.axialCapacity, 5.0)
        assertEquals(1200.0 / 507.2, r.axialUtilization, 0.02)
        assertFalse("1200 kN is 2.4 times the buckling capacity", r.isSafe)
        assertEquals("UNSAFE", SteelVerdictText.label(r.assessed, r.isSafe))
    }

    @Test
    fun `the section search uses the same buckling check as the verdict`() {
        // The lightest section cannot carry 1200 kN at KL = 6000 mm, so automatic selection must move past it: a search
        // that used the squash capacity would stop at the lightest section and then report it unsafe.
        val r = SteelFrameDesign.designSingleMember(
            steelMember(null, FrameMemberType.Column, klMm = 6000.0),
            null, null, DesignCode.ECP, 355.0,
            envelope(axialKn = -1200.0)
        )
        assertTrue(r.assessed)
        assertTrue("a section that passes its own buckling check is chosen", r.isSafe)
        assertTrue("the lightest section is not it", r.selectedSection != lightestSectionName())
        assertTrue("the reported capacity carries the same check", r.axialUtilization <= 1.0 + 1e-9)
    }

    @Test
    fun `a brace in tension needs no buckling length and is assessed on its tension capacity`() {
        // IPE 300: A = 53.8 cm2, so phi Fy A = 0.80 x 355 x 5380 / 1000 = 1527.9 kN in tension.
        val r = SteelFrameDesign.designSingleMember(
            steelMember("IPE 300", FrameMemberType.Brace),
            null, null, DesignCode.ECP, 355.0,
            envelope(axialKn = 300.0)
        )
        assertTrue("tension needs no KL, so the member is assessed", r.assessed)
        assertEquals(1527.9, r.axialCapacity, 2.0)
        assertTrue(r.isSafe)
        assertEquals("SAFE", SteelVerdictText.label(r.assessed, r.isSafe))
        assertEquals("no compression check ran", 0.0, r.klMm, 1e-9)
    }

    @Test
    fun `a brace in compression without a declared length is not assessed`() {
        val r = SteelFrameDesign.designSingleMember(
            steelMember("IPE 300", FrameMemberType.Brace),
            null, null, DesignCode.ECP, 355.0,
            envelope(axialKn = -300.0)
        )
        assertFalse(r.assessed)
        assertTrue("the reason names the input and the sign: '${r.reason}'", r.reason.contains("compression"))
    }

    @Test
    fun `a beam carrying beam-column axial is refused as a beam, with the threshold named`() {
        // IPE 400: phi Pn (squash) = 2399 kN, so the H1-1b threshold is 0.2 x 2399 = 479.8 kN.
        val r = SteelFrameDesign.designSingleMember(
            steelMember("IPE 400", FrameMemberType.Beam),
            null, null, DesignCode.ECP, 355.0,
            envelope(axialKn = -600.0, momentKnM = 20.0)
        )
        assertFalse("a beam-column is not a beam this page designs", r.assessed)
        assertFalse(r.isSafe)
        assertTrue("the threshold is named: '${r.reason}'", r.reason.contains("0.2 phi Pn"))
        assertTrue("the clause is named: '${r.reason}'", r.reason.contains("H1-1b"))
    }

    @Test
    fun `ECP shear takes phi_v 0_85 from 5_2_2 and AISC keeps 0_90`() {
        // ECP 205-LRFD 5.2.2 prints phi_v = 0.85 for unstiffened webs; 5.2.1 takes Aw as the overall depth
        // times tw, and Eq 5.22 is Vn = 0.6 Fyw Aw.
        // IPE 300: d = 300 mm, tw = 7.1 mm, Fy 355 -> Vn = 0.6 * 355 * 300 * 7.1 = 453.69 kN
        //   0.85 x 453.69 = 385.64 kN (5.2.2)
        //   0.90 x 453.69 = 408.32 kN (what this route returned for ECP before)
        // h/tw = (300 - 2*10.7)/7.1 = 39.24, below 112/sqrt(3.62) = 58.9, so Eq 5.22 applies unreduced.
        val ecp = SteelFrameDesign.designSingleMember(
            steelMember("IPE 300", FrameMemberType.Beam), null, null, DesignCode.ECP, 355.0
        )
        assertEquals("ECP shear capacity at phi_v 0.85", 385.64, ecp.shearCapacity, 0.1)

        val aisc = SteelFrameDesign.designSingleMember(
            steelMember("IPE 300", FrameMemberType.Beam), null, null, DesignCode.ACI, 355.0
        )
        assertEquals("AISC keeps 0.90", 408.32, aisc.shearCapacity, 0.1)
    }

    @Test
    fun `ECP shear follows the h over tw ranges of 5_2_2`() {
        // ECP 205-LRFD 5.2.2: 5.22 while h/tw <= 112/sqrt(Fyw), 5.23 up to 139/sqrt(Fyw), 5.24 above it,
        // with Fyw in t/cm2. At Fy 355, Fyw = 3.6200 t/cm2, so the two limits are 58.866 and 73.057.
        // W16x26 (d 399, tw 6.3, tf 8.8): h/tw = (399 - 17.6)/6.3 = 60.540, inside 5.23.
        //   0.6 * 355 * 399 * 6.3 = 535.42 kN, which the route used to credit whole
        //   5.23 scales it by 58.866/60.540 = 0.97235 -> 520.62 kN, and phi_v 0.85 gives 442.52 kN
        val w = SteelFrameDesign.designSingleMember(
            steelMember("W16×26", FrameMemberType.Beam), null, null, DesignCode.ECP, 355.0
        )
        assertEquals("5.23 on a W16x26 at Fy 355", 442.52, w.shearCapacity, 0.2)
    }

    @Test
    fun `the 5_22, 5_23 and 5_24 branches are pinned either side of both limits`() {
        fun sec(d: Double, tw: Double, tf: Double) = SteelTables.SectionProperties(
            "synthetic", d, 200.0, tw, tf, 100.0, 50.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0
        )
        // Fy 355: limits 58.866 and 73.057.
        // h/tw = 58.0 (d 600, tw 10, tf 10), 5.22: Vn = 0.6*355*600*10 = 1278.00 kN, phi -> 1086.30
        assertEquals(1086.30, SteelFrameDesign.shearCapacityKn(sec(600.0, 10.0, 10.0), 355.0, DesignCode.ECP), 0.2)
        // h/tw = 59.5 (tf 2.5), 5.23: 1278.00 * 58.866/59.5 = 1264.38 kN, phi -> 1074.72
        assertEquals(1074.72, SteelFrameDesign.shearCapacityKn(sec(600.0, 10.0, 2.5), 355.0, DesignCode.ECP), 0.2)
        // h/tw = 129.333 (d 800, tw 6, tf 12), 5.24: (800*6/100)*9500/129.333^2 = 27.26 tons
        //   = 267.34 kN, phi -> 227.24, against 869.04 kN unreduced
        assertEquals(227.24, SteelFrameDesign.shearCapacityKn(sec(800.0, 6.0, 12.0), 355.0, DesignCode.ECP), 0.2)
        // AISC is untouched: 0.90 * 0.6 * 355 * 600 * 10 = 1150.20 kN
        assertEquals(1150.20, SteelFrameDesign.shearCapacityKn(sec(600.0, 10.0, 10.0), 355.0, DesignCode.ACI), 0.2)
        // Above h/tw = 260 the clause hands the web to chapter 6: the route refuses it, and the refusal names
        // the measured ratio, the 260 limit and chapter 6 rather than saying "not supported".
        assertTrue(SteelFrameDesign.outsideShearHtwRange(sec(1200.0, 4.0, 10.0), 355.0))
        assertFalse(SteelFrameDesign.outsideShearHtwRange(sec(800.0, 6.0, 12.0), 355.0))
        val refusal = SteelFrameDesign.shearRefusalReason(sec(1200.0, 4.0, 10.0), 355.0)
        assertNotNull("a web above 260 is refused", refusal)
        assertTrue("names the ratio: $refusal", refusal!!.contains("295.0"))
        assertTrue("names the limit: $refusal", refusal.contains("260"))
        assertTrue("names the clause: $refusal", refusal.contains("5.2.2"))
        assertTrue("names what governs instead: $refusal", refusal.contains("chapter 6"))
        assertEquals("inside the clause, nothing to refuse", null, SteelFrameDesign.shearRefusalReason(sec(800.0, 6.0, 12.0), 355.0))
    }

    @Test
    fun `a beam with no axial demand keeps its flexure and shear verdict`() {
        val r = SteelFrameDesign.designSingleMember(
            steelMember("IPE 400", FrameMemberType.Beam),
            null, null, DesignCode.ECP, 355.0,
            envelope(axialKn = 0.0, momentKnM = 50.0)
        )
        assertTrue(r.assessed)
        assertTrue(r.isSafe)
        assertEquals(0.0, r.axialUtilization, 1e-12)
        assertEquals("SAFE", SteelVerdictText.label(r.assessed, r.isSafe))
    }
}
