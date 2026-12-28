package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Arabic wording of the SBC confinement block's remaining prose, and the proof that the prose itself did not move.
 *
 * Two claims, and they are different claims:
 *  - each sentence names the numbers its own kind carries and not the ones another kind carries - the joint sentence
 *    must claim the 18.8.3.2 half only when the reduction applied, and the column sentence must never claim it;
 *  - the English prose the sheet and the PDF read is the same string it was, with the pieces index-parallel to it.
 */
class ConfinementSentenceArabicTest {

    private fun member(id: Int, type: FrameMemberType, nodeI: Int, nodeJ: Int, w: Double, d: Double) =
        FrameMember(
            id = id, nodeI = nodeI, nodeJ = nodeJ,
            materialType = FrameMaterialType.Concrete, memberType = type,
            concreteSection = ConcreteSectionProps(w, d, 30.0, 420.0, 40.0)
        )

    private fun design(
        m: FrameMember, spacing: Double, tieDia: Double = 10.0, legs: Int = 2,
        barDia: Double = 16.0, asProvided: Double = 0.0, axialKn: Double = 0.0
    ): ConcreteMemberDesignResult = ConcreteMemberDesignResult(
        memberId = m.id, memberName = "M${m.id}", memberType = m.memberType,
        section = m.concreteSection!!, maxMoment = 0.0, maxShear = 0.0, axialForce = axialKn,
        asProvided = asProvided, barDia = barDia,
        stirrupDia = tieDia, stirrupSpacing = spacing, stirrupLegs = legs
    )

    private val nodes = listOf(
        FrameNode(1, 0.0, 0.0, SupportType.Fixed),
        FrameNode(2, 0.0, 3000.0)
    )

    // ── the wording itself ──────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun eachReason_namesItsOwnClause() {
        val confinement = ConfinementSentenceArabic.reason(
            ConfinementSentenceArabic.ReasonPieces(ConfinementSentenceArabic.ReasonKind.NOT_SFRS_CONFINEMENT)
        )
        assertTrue(confinement.contains("18.6.4"))
        assertTrue(confinement.contains("18.7.5"))
        assertFalse("the confinement reason must not borrow the joint clause: $confinement", confinement.contains("18.8.3"))

        val joints = ConfinementSentenceArabic.reason(
            ConfinementSentenceArabic.ReasonPieces(ConfinementSentenceArabic.ReasonKind.NOT_SFRS_JOINTS)
        )
        assertTrue(joints.contains("18.8.3"))
        assertFalse("the joint reason must not borrow the confinement clauses: $joints", joints.contains("18.6.4"))
    }

    @Test
    fun aNotFormedSentence_namesTheMemberOrTheNodeItIsAbout() {
        val missing = ConfinementSentenceArabic.notFormed(
            ConfinementSentenceArabic.NotFormedPieces(
                ConfinementSentenceArabic.NotFormedKind.MISSING_BAR_OR_SECTION, memberName = "M3"
            )
        )
        assertTrue(missing.startsWith("M3:"))
        val length = ConfinementSentenceArabic.notFormed(
            ConfinementSentenceArabic.NotFormedPieces(
                ConfinementSentenceArabic.NotFormedKind.LENGTH_UNREADABLE, memberName = "M4"
            )
        )
        assertTrue(length.startsWith("M4:"))
        assertFalse("the length sentence is about the member, not a joint: $length", length.contains("العقدة"))

        val jointDesign = ConfinementSentenceArabic.notFormed(
            ConfinementSentenceArabic.NotFormedPieces(
                ConfinementSentenceArabic.NotFormedKind.JOINT_COLUMN_NO_DESIGN, nodeId = 7
            )
        )
        assertTrue(jointDesign.contains("7"))
        assertTrue(jointDesign.contains("العقدة"))
    }

    @Test
    fun theBeamConsequence_namesTheSpacingTheZoneTheLimitAndTheFirstHoop() {
        val text = ConfinementSentenceArabic.consequence(
            ConfinementSentenceArabic.ConsequencePieces(
                ConfinementSentenceArabic.ConsequenceKind.BEAM_SPACING,
                memberName = "B1", spacingMm = 200.0, zoneMm = 1000.0, maxSpacingMm = 96.0, firstHoopMm = 50.0
            )
        )
        listOf("B1", "200", "1000", "96", "50").forEach {
            assertTrue("the beam sentence must name $it: $text", text.contains(it))
        }
        assertTrue(text.contains("18.6.4.4"))
    }

    @Test
    fun theColumnConsequence_namesItsOwnNumbers_andNeverTheJointHalf() {
        val text = ConfinementSentenceArabic.consequence(
            ConfinementSentenceArabic.ConsequencePieces(
                ConfinementSentenceArabic.ConsequenceKind.COLUMN_SPACING_AND_AMOUNT,
                memberName = "C1", spacingMm = 100.0, maxSpacingMm = 100.0, legs = 3, tieDiaMm = 10.0,
                loMm = 500.0, providedRatio = 0.0073631, requiredRatio = 0.0096429
            )
        )
        listOf("C1", "3", "10", "100", "500", "0.00736", "0.00964").forEach {
            assertTrue("the column sentence must name $it: $text", text.contains(it))
        }
        assertFalse("the column sentence must not claim the joint's half: $text", text.contains("تنصيف"))
    }

    @Test
    fun theJointConsequence_claimsTheHalfOnlyWhenItApplied() {
        val base = ConfinementSentenceArabic.ConsequencePieces(
            ConfinementSentenceArabic.ConsequenceKind.JOINT_HOOPS,
            nodeId = 5, spacingMm = 75.0, maxSpacingMm = 100.0, legs = 3, tieDiaMm = 10.0,
            providedRatio = 0.0098175, requiredRatio = 0.0096429
        )
        val halved = ConfinementSentenceArabic.consequence(base.copy(halvedBy18832 = true))
        listOf("5", "10", "75", "3", "0.00982", "0.00964").forEach {
            assertTrue("the joint sentence must name $it: $halved", halved.contains(it))
        }
        assertTrue("the half is claimed when it applied: $halved", halved.contains("تنصيف"))

        val notHalved = ConfinementSentenceArabic.consequence(base.copy(halvedBy18832 = false))
        assertFalse("the half is not claimed when it did not apply: $notHalved", notHalved.contains("تنصيف"))
    }

    // ── the prose the sheet and the PDF read ──────────────────────────────────────────────────────────────────

    @Test
    fun aFailingBeamRow_carriesPiecesIndexParallelWithItsProse() {
        val m = member(2, FrameMemberType.Beam, 1, 2, 300.0, 500.0)
        // Spacing 200 mm against the 6 db limit of 96 mm, so the row fails and prints a consequence.
        val row = SbcCh18Confinement.check(
            nodes = nodes, members = listOf(m),
            designs = listOf(design(m, spacing = 200.0)), isPartOfSfrs = true
        ).rows.single()

        assertTrue("the prose is still the engine's: ${row.consequence}", row.consequence.startsWith("18.6.4.4: M2"))
        assertNotNull("the row carries the consequence as pieces", row.consequencePieces)
        assertEquals(
            ConfinementSentenceArabic.ConsequenceKind.BEAM_SPACING,
            row.consequencePieces!!.kind
        )
        assertEquals("pieces are index-parallel with the prose list", row.notFormed.size, row.notFormedPieces.size)
        assertEquals(200.0, row.consequencePieces!!.spacingMm, 1e-9)
        assertEquals(1000.0, row.consequencePieces!!.zoneMm, 1e-9)
        assertEquals(row.maxSpacingMm, row.consequencePieces!!.maxSpacingMm, 1e-9)
    }

    @Test
    fun aPassingBeamRow_printsNoConsequence_andCarriesNone() {
        val m = member(3, FrameMemberType.Beam, 1, 2, 300.0, 500.0)
        val row = SbcCh18Confinement.check(
            nodes = nodes, members = listOf(m),
            designs = listOf(design(m, spacing = 75.0)), isPartOfSfrs = true
        ).rows.single()
        assertEquals("", row.consequence)
        assertNull("a row that passes has nothing to say", row.consequencePieces)
        assertEquals(row.notFormed.size, row.notFormedPieces.size)
        assertTrue("the fyt note is on the row", row.notFormed.any { it.startsWith("fyt is the section's fy") })
        assertTrue(
            "and it is carried as a piece in the same position",
            row.notFormedPieces.any { it.kind == ConfinementSentenceArabic.NotFormedKind.FYT_NOTE }
        )
    }

    @Test
    fun aFrameOutsideTheSfrs_carriesTheReasonItPrints() {
        val m = member(4, FrameMemberType.Beam, 1, 2, 300.0, 500.0)
        val result = SbcCh18Confinement.check(
            nodes = nodes, members = listOf(m),
            designs = listOf(design(m, spacing = 75.0)), isPartOfSfrs = false
        )
        assertFalse(result.assessed)
        assertTrue(result.reason.startsWith("The frame is not designated as part of the seismic-force-resisting system"))
        assertEquals(
            ConfinementSentenceArabic.ReasonKind.NOT_SFRS_CONFINEMENT,
            result.reasonPieces!!.kind
        )
    }
}
