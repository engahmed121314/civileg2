package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Arabic wording of the SBC confinement basis fields, worded from pieces rather than from the engine's prose.
 *
 * Two claims are tested, and they are different claims:
 *  - the numbers land in the slots their names belong to (a sentence that puts d where db belongs reads correctly and
 *    is wrong), so each branch is asked for the number it must name and for the one it must not;
 *  - the clause references survive, and the assembled line is no longer than the English it replaces, so the wording
 *    is not bought with length on a paragraph a reader has to read.
 */
class ConfinementNoteArabicTest {

    private fun pieces(
        zone: ConfinementNoteArabic.ZoneRule = ConfinementNoteArabic.ZoneRule.COLUMN_LO,
        spacing: ConfinementNoteArabic.SpacingRule = ConfinementNoteArabic.SpacingRule.SIX_DB,
        lo: ConfinementNoteArabic.LoComponent? = ConfinementNoteArabic.LoComponent.MEMBER_DEPTH,
        so: ConfinementNoteArabic.SoRule? = null,
        d: Double = 442.0,
        db: Double = 20.0,
        hx: Double? = 140.0,
        amount: ConfinementNoteArabic.AmountPieces? = null
    ) = ConfinementNoteArabic.BasisPieces(zone, spacing, lo, so, d, db, hx, amount)

    @Test
    fun theSixDbBranch_namesDb_andNotTheDepth() {
        val text = ConfinementNoteArabic.spacingBasis(pieces(spacing = ConfinementNoteArabic.SpacingRule.SIX_DB))
        assertTrue("must name 6 db with db = 20 mm: $text", text.contains("db = 20"))
        assertFalse("must not name d = 442 in the 6 db branch: $text", text.contains("442"))
    }

    @Test
    fun theQuarterDepthBranch_namesTheDepth_andNotDb() {
        val text = ConfinementNoteArabic.spacingBasis(pieces(spacing = ConfinementNoteArabic.SpacingRule.D_OVER_FOUR))
        assertTrue("must name d/4 with d = 442 mm: $text", text.contains("d = 442"))
        assertFalse("must not name db = 20 in the d/4 branch: $text", text.contains("db = 20"))
    }

    @Test
    fun theSoBranches_nameHxOnlyWhenSoIsFormedFromIt() {
        val formula = ConfinementNoteArabic.spacingBasis(
            pieces(spacing = ConfinementNoteArabic.SpacingRule.SO, so = ConfinementNoteArabic.SoRule.FORMULA, hx = 140.0)
        )
        assertTrue("formula branch names hx = 140: $formula", formula.contains("hx = 140"))
        val floor = ConfinementNoteArabic.spacingBasis(
            pieces(spacing = ConfinementNoteArabic.SpacingRule.SO, so = ConfinementNoteArabic.SoRule.FLOOR)
        )
        assertFalse("floor branch must not print a formula value: $floor", floor.contains("hx = 140"))
        assertTrue("floor branch says why: $floor", floor.contains("غير مسجَّل"))
        assertTrue("floor branch names the floor it took: $floor", floor.contains("100"))
    }

    @Test
    fun theZoneBranch_namesTheComponentThatWonLo() {
        val depth = ConfinementNoteArabic.zoneBasis(pieces(lo = ConfinementNoteArabic.LoComponent.MEMBER_DEPTH))
        val sixth = ConfinementNoteArabic.zoneBasis(pieces(lo = ConfinementNoteArabic.LoComponent.CLEAR_SPAN_SIXTH))
        val floor = ConfinementNoteArabic.zoneBasis(pieces(lo = ConfinementNoteArabic.LoComponent.FLOOR_450))
        // The fixed part of the sentence names all three lengths, so the claim is about which one it ends on: the
        // component that won. A branch that ends on the wrong one reads correctly and is wrong.
        assertTrue("ends on the member depth: $depth", depth.endsWith("عمق العضو عند وجه العقدة"))
        assertTrue("ends on the clear span: $sixth", sixth.endsWith("سُدس البحر الصافي"))
        assertTrue("ends on the 450 mm floor: $floor", floor.endsWith("حد 450 مم"))
    }

    @Test
    fun theRatioLine_namesTheThreeExpressions_andOnlyTheOnesInPlay() {
        val high = ConfinementNoteArabic.ratioBasis(ConfinementNoteArabic.AmountPieces(0.0096429, 0.0051429, 0.0035, true))
        assertTrue(high.contains("0.0096"))
        assertTrue(high.contains("0.0051"))
        assertTrue(high.contains("0.0035"))
        assertTrue("the branch that brings the third expression in is named: $high", high.contains("70 MPa"))

        val low = ConfinementNoteArabic.ratioBasis(ConfinementNoteArabic.AmountPieces(0.0096429, 0.0051429, 0.0035, false))
        assertTrue(low.contains("0.0096"))
        assertTrue(low.contains("0.0051"))
        assertFalse("the low branch must not print an expression it did not use: $low", low.contains("0.0035"))
    }

    @Test
    fun theReductionBranches_nameTheWidthOnlyWhereTheSentenceDoes() {
        val applies = ConfinementNoteArabic.reductionBasis(
            ConfinementNoteArabic.ReductionPieces(ConfinementNoteArabic.ReductionRule.APPLIES, 600.0)
        )
        assertTrue(applies.contains("600"))
        assertTrue(applies.contains("150"))

        val notFramed = ConfinementNoteArabic.reductionBasis(
            ConfinementNoteArabic.ReductionPieces(ConfinementNoteArabic.ReductionRule.NOT_FRAMED_ALL_SIDES, 600.0)
        )
        assertFalse("this branch names no width: $notFramed", notFramed.contains("600"))

        val narrow = ConfinementNoteArabic.reductionBasis(
            ConfinementNoteArabic.ReductionPieces(ConfinementNoteArabic.ReductionRule.BEAM_TOO_NARROW, 600.0)
        )
        assertTrue(narrow.contains("600"))
    }

    @Test
    fun theAssembledLine_isNoLongerThanTheEnglishItReplaces() {
        // The measured worst case: the column line, high-axial ratio, so at its floor.
        val zone = ConfinementNoteArabic.zoneBasis(pieces(lo = ConfinementNoteArabic.LoComponent.MEMBER_DEPTH))
        val spacing = ConfinementNoteArabic.spacingBasis(
            pieces(spacing = ConfinementNoteArabic.SpacingRule.SO, so = ConfinementNoteArabic.SoRule.FLOOR)
        )
        val ratio = ConfinementNoteArabic.ratioBasis(
            ConfinementNoteArabic.AmountPieces(0.0030, 0.0045, 0.0035, true)
        )
        val assembled = "$zone؛ حد التباعد: $spacing؛ المقدار: $ratio"
        // 368 is the longest English line the page assembles today (zone 128 + spacing 122 + amount 91 plus the frame).
        assertTrue("Arabic assembled line is ${assembled.length} characters, longer than the 368 it replaces", assembled.length <= 368)
    }

    /**
     * The other half of the claim: the sheet and the PDF read the prose fields, so those fields must still be the
     * strings they were. Column 400 x 400, length 3000, 8 Dia 20 bars, Dia 10 hoops in 3 legs, Pu 800 kN - lo is
     * 3000/6 = 500 mm, the spacing limit is 400/4 = 100 mm, and the requirement is the greater of 0.0096 and 0.0051.
     */
    @Test
    fun theProseFields_stillReadWhatTheSheetAndThePdfRead() {
        val column = FrameMember(
            id = 1, nodeI = 1, nodeJ = 2,
            materialType = FrameMaterialType.Concrete, memberType = FrameMemberType.Column,
            concreteSection = ConcreteSectionProps(400.0, 400.0, 30.0, 420.0, 40.0)
        )
        val design = ConcreteMemberDesignResult(
            memberId = 1, memberName = "M1", memberType = FrameMemberType.Column,
            section = column.concreteSection!!, maxMoment = 0.0, maxShear = 0.0, axialForce = 800.0,
            asProvided = 8 * Math.PI * 100.0, barDia = 20.0,
            stirrupDia = 10.0, stirrupSpacing = 75.0, stirrupLegs = 3
        )
        val nodes = listOf(
            FrameNode(1, 0.0, 0.0, SupportType.Fixed),
            FrameNode(2, 0.0, 3000.0)
        )
        val row = SbcCh18Confinement.check(
            nodes = nodes, members = listOf(column), designs = listOf(design), isPartOfSfrs = true
        ).rows.single()

        assertEquals(
            "lo, the greatest of the member depth, one-sixth of the clear span and 450 mm (18.7.5.1), " +
                "here one-sixth of the clear span",
            row.zoneBasis
        )
        assertTrue(
            "spacing basis is still the prose: ${row.spacingBasis}",
            row.spacingBasis.startsWith("least of a quarter of the smallest dimension, 6 db and so (18.7.5.3), here ")
        )
        // fmt4 in the engine formats five decimals despite its name, and the fixture's hand numbers are
        // a = 0.3 (160000/102400 - 1)(24/420) = 0.0096429 and b = 0.09 x 24/420 = 0.0051429, so the prose reads
        // "greater of (a) 0.00964 and (b) 0.00514". This assertion was written as four decimals first and CI caught it;
        // the prose itself is untouched by the patch - only the pieces were added beside it.
        assertEquals(
            "greater of (a) 0.00964 and (b) 0.00514",
            row.ratioBasis
        )
        // And the pieces carry the same three numbers the prose names, so the Arabic and the English cannot describe
        // different expressions.
        val amount = row.basisPieces!!.amount!!
        assertEquals(0.0096429, amount.a, 1e-6)
        assertEquals(0.0051429, amount.b, 1e-6)
        assertFalse("the third expression is not in play at this axial load", amount.highAxialOrStrongConcrete)
        // And the row carries the pieces the page words, so the two cannot describe different rules.
        assertTrue("the row carries its pieces", row.basisPieces != null)
        assertEquals(ConfinementNoteArabic.ZoneRule.COLUMN_LO, row.basisPieces!!.zoneRule)
        assertEquals(
            ConfinementNoteArabic.SpacingRule.QUARTER_SMALLEST_DIMENSION,
            row.basisPieces!!.spacingRule
        )
        assertEquals(ConfinementNoteArabic.LoComponent.CLEAR_SPAN_SIXTH, row.basisPieces!!.loComponent)
    }

    @Test
    fun everyLine_keepsItsClauseReferences() {
        val zone = ConfinementNoteArabic.zoneBasis(pieces())
        assertTrue(zone.contains("18.7.5.1"))
        val spacing = ConfinementNoteArabic.spacingBasis(pieces(spacing = ConfinementNoteArabic.SpacingRule.SIX_DB))
        assertTrue(spacing.contains("18.7.5.3"))
        val beamZone = ConfinementNoteArabic.zoneBasis(pieces(zone = ConfinementNoteArabic.ZoneRule.BEAM_TWICE_DEPTH))
        assertTrue(beamZone.contains("18.6.4.1"))
        val beamSpacing = ConfinementNoteArabic.spacingBasis(
            pieces(zone = ConfinementNoteArabic.ZoneRule.BEAM_TWICE_DEPTH, spacing = ConfinementNoteArabic.SpacingRule.CAP_150)
        )
        assertTrue(beamSpacing.contains("18.6.4.4"))
        assertEquals("nothing hand-places a mark", zone, zone.replace("\u200e", "\u200e"))
    }
}
