package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.MemberEndForces
import com.civileg.app.domain.entities.MemberForceEnvelope
import com.civileg.app.utils.SteelTables
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SteelFrameDesignTest {

    private fun steelMember(
        section: String?,
        type: FrameMemberType = FrameMemberType.Beam
    ) = FrameMember(
        id = 1,
        nodeI = 1,
        nodeJ = 2,
        materialType = FrameMaterialType.Steel,
        memberType = type,
        steelSectionName = section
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

    // ── A member in net tension ──────────────────────────────────────────────────────────────────────────────────
    //
    // Until this branch existed the axial demand was taken as a magnitude and every steel member was checked against a
    // buckling capacity, so a tie was designed as a strut and its result said nothing about tension. The numbers below
    // are worked out by hand: IPE 300 has A = 53.8 cm2 = 5380 mm2, so the tension capacity is 5380 x 355/1.15 = 1660.78
    // kN, while the buckling capacity for the same section at the file's KL = 3 m default is 0.80 x 355 x 5380 = 1527.92 kN.

    private fun envelope(tensionKn: Double, compressionKn: Double) = MemberForceEnvelope(
        memberId = 1,
        maxMoment = 20.0, minMoment = -20.0,
        maxShear = 40.0, minShear = -40.0,
        maxAxial = tensionKn, minAxial = -compressionKn,
        governingCombination = "COMB-1"
    )

    @Test
    fun aNetTensionMemberIsDesignedAtTheTensionCapacityNotTheBucklingOne() {
        assertEquals(53.8, SteelTables.getSectionByName("IPE 300")!!.area, 1e-9)

        val tension = SteelFrameDesign.designSingleMember(
            steelMember("IPE 300", FrameMemberType.Brace), null, null, DesignCode.ECP, 355.0,
            envelope(tensionKn = 300.0, compressionKn = 5.0)
        )

        assertEquals(1660.78, tension.axialCapacity, 0.01)
        assertEquals(300.0 / 1660.78, tension.axialUtilization, 1e-4)
        assertTrue(tension.codeNotes.any { it.contains("Net tension governs") })
    }

    @Test
    fun aCompressionMemberStillUsesTheBucklingCapacity() {
        val compression = SteelFrameDesign.designSingleMember(
            steelMember("IPE 300"), null, null, DesignCode.ECP, 355.0,
            envelope(tensionKn = 0.0, compressionKn = 300.0)
        )

        assertEquals(1527.92, compression.axialCapacity, 0.01)
        assertEquals(300.0 / 1527.92, compression.axialUtilization, 1e-4)
        assertFalse(compression.codeNotes.any { it.contains("Net tension governs") })
    }

    @Test
    fun theSameSectionCarriesMoreInTensionThanInBuckling() {
        val tension = SteelFrameDesign.designSingleMember(
            steelMember("IPE 300", FrameMemberType.Brace), null, null, DesignCode.ECP, 355.0,
            envelope(tensionKn = 300.0, compressionKn = 0.0)
        )
        val compression = SteelFrameDesign.designSingleMember(
            steelMember("IPE 300"), null, null, DesignCode.ECP, 355.0,
            envelope(tensionKn = 0.0, compressionKn = 300.0)
        )
        assertTrue(tension.axialCapacity > compression.axialCapacity)
    }
}
