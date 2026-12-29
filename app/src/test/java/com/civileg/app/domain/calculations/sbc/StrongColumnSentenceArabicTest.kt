package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Arabic wording of the 18.7.3.2 strong-column card, and the proof that its prose did not move.
 *
 * The wording tests run on the object alone. The last three build the same joint the engine test builds, so the prose
 * the sheet and the PDF read is pinned to the string it was, and the pieces are proved index-parallel with it.
 */
class StrongColumnSentenceArabicTest {

    private val colSection = ConcreteSectionProps(width = 400.0, depth = 400.0, fcu = 30.0, fy = 420.0, cover = 50.0)
    private val beamSection = ConcreteSectionProps(width = 300.0, depth = 500.0, fcu = 30.0, fy = 420.0, cover = 50.0)

    private val nodes = listOf(
        FrameNode(1, 0.0, 0.0, SupportType.Fixed),
        FrameNode(2, 0.0, 3.0, SupportType.Free),
        FrameNode(3, 0.0, 6.0, SupportType.Free),
        FrameNode(4, -5.0, 3.0, SupportType.Free),
        FrameNode(5, 5.0, 3.0, SupportType.Free)
    )
    private val members = listOf(
        FrameMember(1, 1, 2, FrameMaterialType.Concrete, FrameMemberType.Column, colSection),
        FrameMember(2, 2, 3, FrameMaterialType.Concrete, FrameMemberType.Column, colSection),
        FrameMember(3, 4, 2, FrameMaterialType.Concrete, FrameMemberType.Beam, beamSection),
        FrameMember(4, 2, 5, FrameMaterialType.Concrete, FrameMemberType.Beam, beamSection)
    )

    private fun designs(columnSteel: Double) = listOf(
        ConcreteMemberDesignResult(1, "C1", FrameMemberType.Column, colSection, 0.0, 0.0, 800.0,
            asProvided = columnSteel, barDia = 20.0),
        ConcreteMemberDesignResult(2, "C2", FrameMemberType.Column, colSection, 0.0, 0.0, 800.0,
            asProvided = columnSteel, barDia = 20.0),
        ConcreteMemberDesignResult(3, "B1", FrameMemberType.Beam, beamSection, 0.0, 0.0, 0.0,
            asTop = 1200.0, asBot = 1200.0, barDia = 20.0),
        ConcreteMemberDesignResult(4, "B2", FrameMemberType.Beam, beamSection, 0.0, 0.0, 0.0,
            asTop = 1200.0, asBot = 1200.0, barDia = 20.0)
    )

    private fun solve(name: String, axialColumnKn: Double) = CombinationSolve(
        combination = name,
        memberEndForces = listOf(
            MemberEndForces(memberId = 1, fi_x = axialColumnKn, fj_x = -axialColumnKn),
            MemberEndForces(memberId = 2, fi_x = axialColumnKn, fj_x = -axialColumnKn),
            MemberEndForces(memberId = 3),
            MemberEndForces(memberId = 4)
        )
    )

    // ── the wording ────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun theSfrsReason_namesTheClausesAndSaysWhatToDo() {
        val text = StrongColumnSentenceArabic.reason(
            StrongColumnSentenceArabic.ReasonPieces(StrongColumnSentenceArabic.ReasonKind.NOT_SFRS)
        )
        assertTrue(text.contains("18.6.1.1"))
        assertTrue(text.contains("18.7.1.1"))
        assertTrue("it says which check the designation is for: $text", text.contains("18.7.3.2"))
        assertFalse("it must not borrow the joint's clause: $text", text.contains("18.8.3"))
    }

    @Test
    fun theNoCombinationReason_namesTheClauseItCannotEvaluate() {
        val text = StrongColumnSentenceArabic.reason(
            StrongColumnSentenceArabic.ReasonPieces(StrongColumnSentenceArabic.ReasonKind.NO_SOLVED_COMBINATION)
        )
        assertTrue(text.contains("18.7.3.2"))
        assertFalse(text.contains("18.8.3"))
    }

    @Test
    fun aBeamsNoStrengthSentence_namesTheDirectionThatWasMissing() {
        val top = StrongColumnSentenceArabic.notFormed(
            StrongColumnSentenceArabic.NotFormedPieces(
                StrongColumnSentenceArabic.NotFormedKind.BEAMS_NO_STRENGTH, nodeId = 4,
                direction = StrongColumnSentenceArabic.Direction.TOP_STEEL
            )
        )
        val bottom = StrongColumnSentenceArabic.notFormed(
            StrongColumnSentenceArabic.NotFormedPieces(
                StrongColumnSentenceArabic.NotFormedKind.BEAMS_NO_STRENGTH, nodeId = 4,
                direction = StrongColumnSentenceArabic.Direction.BOTTOM_STEEL
            )
        )
        assertTrue("names the node: $top", top.contains("4"))
        assertTrue("top steel in tension: $top", top.contains("العلوي"))
        assertFalse("and not the other face: $top", top.contains("السفلي"))
        assertTrue("bottom steel in tension: $bottom", bottom.contains("السفلي"))
        assertFalse("and not the other face: $bottom", bottom.contains("العلوي"))
    }

    @Test
    fun everyNotFormedKind_namesItsNode_andTheSlabNoteNamesItsClause() {
        for (kind in StrongColumnSentenceArabic.NotFormedKind.entries) {
            val text = StrongColumnSentenceArabic.notFormed(
                StrongColumnSentenceArabic.NotFormedPieces(kind, nodeId = 9)
            )
            assertTrue("non-empty ${kind.name}", text.length > 20)
            if (kind == StrongColumnSentenceArabic.NotFormedKind.SLAB_NOT_MODELLED) {
                assertTrue("the slab note names the clause: $text", text.contains("18.7.3.2"))
                assertTrue("and the sum it makes a lower bound: $text", text.contains("Sum(Mnb)"))
            } else {
                assertTrue("names the node: $text", text.contains("9"))
            }
        }
    }

    @Test
    fun theConsequence_namesTheJointAndBothClauses_andSaysItIsNotApplied() {
        val text = StrongColumnSentenceArabic.consequence(StrongColumnSentenceArabic.ConsequencePieces(nodeId = 6))
        assertTrue(text.contains("6"))
        assertTrue(text.contains("18.7.3.3"))
        assertTrue(text.contains("18.14"))
        assertTrue("says the app does not apply it: $text", text.contains("لا يطبّقه"))
    }

    // ── the prose the sheet and the PDF read ──────────────────────────────────────────────────────────────────

    @Test
    fun aFrameOutsideTheSfrs_keepsItsProse_andCarriesTheReason() {
        val result = SbcCh18StrongColumn.check(
            nodes = nodes, members = members, designs = designs(2513.0),
            solves = listOf(solve("C1", 800.0)), isPartOfSfrs = false
        )
        assertFalse(result.assessed)
        assertTrue(result.reason.startsWith("The frame is not designated as part of the seismic-force-resisting system"))
        assertEquals(
            StrongColumnSentenceArabic.ReasonKind.NOT_SFRS,
            result.reasonPieces!!.kind
        )
    }

    @Test
    fun noSolvedCombination_keepsItsProse_andCarriesTheReason() {
        val result = SbcCh18StrongColumn.check(
            nodes = nodes, members = members, designs = designs(2513.0),
            solves = emptyList(), isPartOfSfrs = true
        )
        assertFalse(result.assessed)
        assertTrue(result.reason.startsWith("No load combination was solved"))
        assertEquals(
            StrongColumnSentenceArabic.ReasonKind.NO_SOLVED_COMBINATION,
            result.reasonPieces!!.kind
        )
    }

    @Test
    fun aFailingJoint_keepsItsProse_andCarriesPiecesIndexParallelWithIt() {
        // 400 mm2 of column steel at Pu = 800 kN is far below the 6/5 the clause asks for, so the row fails.
        val result = SbcCh18StrongColumn.check(
            nodes = nodes, members = members, designs = designs(400.0),
            solves = listOf(solve("C1", 800.0)), isPartOfSfrs = true
        )
        val row = result.rows.first()
        assertFalse(row.passes)
        assertTrue(
            "the prose is still the engine's: ${row.consequence}",
            row.consequence.startsWith("18.7.3.3: the columns framing into joint")
        )
        assertNotNull("the row carries the consequence as pieces", row.consequencePieces)
        assertEquals(row.nodeId, row.consequencePieces!!.nodeId)
        assertEquals("pieces are index-parallel with the prose list", row.notFormed.size, row.notFormedPieces.size)
        assertEquals(
            "the slab note is first, as it is in the prose",
            StrongColumnSentenceArabic.NotFormedKind.SLAB_NOT_MODELLED,
            row.notFormedPieces.first().kind
        )
        assertTrue(row.notFormed.first().startsWith("the slab contribution to the beam strength is not modelled"))
    }

    @Test
    fun aPassingJoint_printsNoConsequence_andCarriesNone() {
        val result = SbcCh18StrongColumn.check(
            nodes = nodes, members = members, designs = designs(2513.0),
            solves = listOf(solve("C1", 800.0)), isPartOfSfrs = true
        )
        val row = result.rows.first()
        assertTrue("this joint passes on the stronger column", row.passes)
        assertEquals("", row.consequence)
        assertNull("a row that passes has nothing to say", row.consequencePieces)
        assertEquals(row.notFormed.size, row.notFormedPieces.size)
    }
}
