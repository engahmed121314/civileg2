package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand numbers for the confinement rules of SBC 304 18.6.4 and 18.7.5.
 *
 * Beam 300 x 500, cover 40, Dia 16 longitudinal, Dia 10 hoops, fcu 30 (f'c 24), fy 420:
 *  - d = 500 - 40 - 10 - 8 = 442 mm, so d/4 = 110.5 mm.
 *  - 6 db = 96 mm, and the 150 mm cap is above both, so the spacing limit is 96 mm.
 *  - The zone is 2 x 500 = 1000 mm from each end (18.6.4.1).
 * Column 400 x 400, cover 40, Dia 20 bars, Dia 10 hoops, 3 legs, 8 bars, fcu 30, fy 420, Pu 800 kN, length 3000:
 *  - hx is not recorded by the design result, so so is taken at its 100 mm floor. 18.7.5.3(c) prints
 *    so = 100 + (350 - hx)/3, not over 150 mm and need not be less than 100 mm, and the floor is the end of the clause
 *    that asks for the closer spacing, so it can only make a row fail that the ceiling would have passed.
 *  - The spacing limit is the least of 400/4 = 100, 6 x 20 = 120 and 100, so 100 mm.
 *  - lo = greatest of 400, 3000/6 = 500 and 450, so 500 mm (18.7.5.1).
 *  - Ag = 160000, Ach = 320 x 320 = 102400, bc = 320 mm.
 *  - Pu = 800 kN is below 0.3 Ag f'c = 0.3 x 160000 x 24 / 1000 = 1152 kN and f'c is below 70 MPa, so the requirement
 *    is the greater of (a) 0.3 (160000/102400 - 1)(24/420) = 0.0096429 and (b) 0.09 x 24/420 = 0.0051429, i.e.
 *    0.0096429.
 *  - With 3 legs of Dia 10, Ash = 235.6194 mm2; at 100 mm spacing Ash/(s bc) = 0.0073631 (fails) and at 75 mm
 *    0.0098175 (passes).
 */
class SbcCh18ConfinementTest {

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
        FrameNode(2, 0.0, 3000.0),
        FrameNode(3, -3000.0, 3000.0),
        FrameNode(4, 3000.0, 3000.0)
    )

    private fun columnDesign(spacing: Double, axialKn: Double = 800.0): Pair<FrameMember, ConcreteMemberDesignResult> {
        val m = member(1, FrameMemberType.Column, 1, 2, 400.0, 400.0)
        return m to design(
            m, spacing = spacing, legs = 3, barDia = 20.0,
            asProvided = 8 * Math.PI * 100.0, axialKn = axialKn
        )
    }

    @Test
    fun beamAt75mm_isInsideTheSixBarDiameterLimit() {
        val m = member(2, FrameMemberType.Beam, 3, 2, 300.0, 500.0)
        val r = SbcCh18Confinement.check(
            nodes = nodes, members = listOf(m),
            designs = listOf(design(m, spacing = 75.0)), isPartOfSfrs = true
        )
        val row = r.rows.single()
        assertEquals(1000.0, row.zoneLengthMm, 1e-9)
        assertEquals(96.0, row.maxSpacingMm, 1e-9)
        assertTrue(row.spacingPasses)
        assertTrue(row.spacingBasis.contains("6 db"))
        assertEquals("SBC 304 18.6.4", row.clause)
    }

    @Test
    fun beamAt100mm_failsAgainst96() {
        val m = member(2, FrameMemberType.Beam, 3, 2, 300.0, 500.0)
        val r = SbcCh18Confinement.check(
            nodes = nodes, members = listOf(m),
            designs = listOf(design(m, spacing = 100.0)), isPartOfSfrs = true
        )
        val row = r.rows.single()
        assertFalse(row.spacingPasses)
        assertTrue(row.consequence.contains("18.6.4.4"))
        assertTrue(row.consequence.contains("50 mm"))
    }

    @Test
    fun columnAt75mm_passesSpacingAndAmount() {
        val (m, d) = columnDesign(spacing = 75.0)
        val r = SbcCh18Confinement.check(nodes = nodes, members = listOf(m), designs = listOf(d), isPartOfSfrs = true)
        val row = r.rows.single()
        assertEquals(500.0, row.zoneLengthMm, 1e-9)
        assertEquals(100.0, row.maxSpacingMm, 1e-9)
        assertEquals(0.0096429, row.requiredRatio, 1e-6)
        assertEquals(0.0098175, row.providedRatio, 1e-6)
        assertTrue(row.spacingPasses)
        assertTrue(row.amountPasses)
        assertTrue(row.ratioBasis.contains("greater of (a)"))
    }

    @Test
    fun columnAt100mm_passesSpacingButFailsTheAmount() {
        val (m, d) = columnDesign(spacing = 100.0)
        val r = SbcCh18Confinement.check(nodes = nodes, members = listOf(m), designs = listOf(d), isPartOfSfrs = true)
        val row = r.rows.single()
        assertEquals(0.0073631, row.providedRatio, 1e-6)
        assertTrue(row.spacingPasses)
        assertFalse(row.amountPasses)
        assertTrue(row.consequence.contains("18.7.5"))
    }

    @Test
    fun highAxialColumn_takesTheGreatestOfThree() {
        // Pu = 2000 kN is above 0.3 Ag f'c = 1152 kN, so (c) enters: 0.2 kf kn Pu/(fyt Ach) = 0.0124006, above (a).
        val (m, d) = columnDesign(spacing = 75.0, axialKn = 2000.0)
        val r = SbcCh18Confinement.check(nodes = nodes, members = listOf(m), designs = listOf(d), isPartOfSfrs = true)
        val row = r.rows.single()
        assertEquals(0.0124006, row.requiredRatio, 1e-6)
        assertTrue(row.ratioBasis.contains("greatest of (a)"))
        assertFalse(row.amountPasses)
    }

    @Test
    fun so_withNoHx_isTheFloorOf100_andSaysSo() {
        val term = SbcCh18Confinement.soOf(null)
        assertEquals(100.0, term.mm, 1e-9)
        assertEquals(ConfinementNoteArabic.SoRule.FLOOR, term.rule)
        assertTrue("the basis names the floor: ${term.basis}", term.basis.contains("100 mm floor"))
        assertFalse("the floor branch must not print a formula value: ${term.basis}", term.basis.contains("hx = "))
    }

    @Test
    fun so_withAnHx_isTheFormulaBetweenTheSameTwoEndsTheColumnPageUses() {
        // 100 + (350 - 140)/3 = 170, over the clause's 150 cap.
        val wide = SbcCh18Confinement.soOf(140.0)
        assertEquals(150.0, wide.mm, 1e-9)
        assertEquals(ConfinementNoteArabic.SoRule.FORMULA, wide.rule)
        assertTrue("the formula branch names hx: ${wide.basis}", wide.basis.contains("hx = 140"))
        // 100 + (350 - 260)/3 = 130, inside both ends.
        assertEquals(130.0, SbcCh18Confinement.soOf(260.0).mm, 1e-9)
        // 100 + (350 - 800)/3 = -50, under the floor: "need not be less than 100 mm".
        assertEquals(100.0, SbcCh18Confinement.soOf(800.0).mm, 1e-9)
        // And the same rule as the single column page, at both ends and in between: one clause, one answer.
        for (hx in listOf(140.0, 260.0, 800.0, 350.0)) {
            assertEquals(
                "the frame path and SBCColumn disagree at hx = $hx",
                SBCColumn.hoopSo(hx), SbcCh18Confinement.soOf(hx).mm, 1e-9
            )
        }
    }

    @Test
    fun aColumnWiderThan400_takesTheFloorAt110mm_whereTheCeilingWouldHavePassed() {
        // 700 x 700, 12 Dia 20 bars, 3 legs of Dia 10 at 110 mm. A quarter of 700 is 175 and 6 db is 120, so so is
        // the governing term: at its 100 mm floor the limit is 100 and 110 mm fails, where the old 150 mm ceiling
        // would have left the limit at 120 and 110 mm would have passed. This is the verdict the ceiling was buying.
        val m = member(1, FrameMemberType.Column, 1, 2, 700.0, 700.0)
        val d = design(m, spacing = 110.0, legs = 3, barDia = 20.0, asProvided = 12 * Math.PI * 100.0, axialKn = 800.0)
        val r = SbcCh18Confinement.check(nodes = nodes, members = listOf(m), designs = listOf(d), isPartOfSfrs = true)
        val row = r.rows.single()
        assertEquals(100.0, row.maxSpacingMm, 1e-9)
        assertFalse("110 mm is over the floor's 100 mm", row.spacingPasses)
        assertEquals(ConfinementNoteArabic.SpacingRule.SO, row.basisPieces!!.spacingRule)
        assertEquals(ConfinementNoteArabic.SoRule.FLOOR, row.basisPieces!!.soRule)
        assertTrue(
            "the row says which end of 18.7.5.3(c) it is at: ${row.notFormed}",
            row.notFormed.any { it.contains("100 mm floor") }
        )
        assertTrue(row.spacingBasis.contains("100 mm floor"))
    }

    @Test
    fun aColumnWhereTheQuarterGoverns_carriesNoFloorNote() {
        // 400 x 400: a quarter is 100 mm, the same number the floor gives, and the quarter is the term the row names.
        // The floor is doing no work here, so the row says nothing about it: a note on every row is furniture.
        val (m, d) = columnDesign(spacing = 75.0)
        val r = SbcCh18Confinement.check(nodes = nodes, members = listOf(m), designs = listOf(d), isPartOfSfrs = true)
        val row = r.rows.single()
        assertEquals(100.0, row.maxSpacingMm, 1e-9)
        assertEquals(ConfinementNoteArabic.SpacingRule.QUARTER_SMALLEST_DIMENSION, row.basisPieces!!.spacingRule)
        assertFalse(
            "the floor note belongs only on a row the floor governs: ${row.notFormed}",
            row.notFormed.any { it.contains("18.7.5.3(c)") }
        )
        assertFalse(row.notFormedPieces.any { it.kind == ConfinementSentenceArabic.NotFormedKind.HX_NOTE })
    }

    @Test
    fun aJointWhereTheQuarterGoverns_carriesNoFloorNoteEither() {
        val (jnodes, members) = jointFrame()
        val r = SbcCh18Confinement.checkJoints(
            nodes = jnodes, members = members, designs = jointDesigns(members, 140.0),
            transverse = listOf(JointTransverseBeams(nodeId = 2, count = 2, widthMm = 300.0)),
            isPartOfSfrs = true
        )
        val row = r.rows.single()
        assertEquals(150.0, row.maxSpacingMm, 1e-9)
        assertFalse(row.notFormedPieces.any { it.kind == ConfinementSentenceArabic.NotFormedKind.HX_NOTE })
    }

    @Test
    fun notPartOfSfrs_isRefused() {
        val (m, d) = columnDesign(spacing = 75.0)
        val r = SbcCh18Confinement.check(nodes = nodes, members = listOf(m), designs = listOf(d), isPartOfSfrs = false)
        assertFalse(r.assessed)
        assertTrue(r.rows.isEmpty())
        assertTrue(r.reason.contains("18.6.4"))
    }

    @Test
    fun aMemberWithNoHoopSize_isNamedNotGuessed() {
        val m = member(2, FrameMemberType.Beam, 3, 2, 300.0, 500.0)
        val d = design(m, spacing = 0.0)
        val r = SbcCh18Confinement.check(nodes = nodes, members = listOf(m), designs = listOf(d), isPartOfSfrs = true)
        assertFalse(r.assessed)
        assertTrue(r.reason.contains("spacing rule cannot be applied"))
    }

    // ---- 18.8.3, the joint ----
    // The column is the 400 x 400 of the member tests: Ash/(s bc) required is 0.0096429 before any reduction, so the
    // 18.8.3.2 half is 0.0048214, and the column's own spacing limit is 100 mm from a quarter of 400.
    // With 3 legs of Dia 10 at 140 mm, Ash/(s bc) = 235.6194 / (140 x 320) = 0.0052594: it passes the halved amount
    // and fails the full one, and 140 mm passes the 150 mm of 18.8.3.2 while failing the 100 mm without it.

    private fun jointFrame(beamWidth: Double = 300.0) = listOf(
        FrameNode(1, 0.0, 0.0, SupportType.Fixed),
        FrameNode(2, 0.0, 3000.0),
        FrameNode(3, -3000.0, 3000.0),
        FrameNode(4, 3000.0, 3000.0)
    ) to listOf(
        member(1, FrameMemberType.Column, 1, 2, 400.0, 400.0),
        member(2, FrameMemberType.Beam, 3, 2, beamWidth, 500.0),
        member(3, FrameMemberType.Beam, 2, 4, beamWidth, 500.0)
    )

    private fun jointDesigns(members: List<FrameMember>, spacing: Double): List<ConcreteMemberDesignResult> =
        members.map { m ->
            if (m.memberType == FrameMemberType.Column)
                design(m, spacing = spacing, legs = 3, barDia = 20.0, asProvided = 8 * Math.PI * 100.0, axialKn = 800.0)
            else design(m, spacing = 100.0, barDia = 16.0, asProvided = 1200.0)
        }

    @Test
    fun allFourSidesWide_halvesTheAmountAndAllows150() {
        val (nodes, members) = jointFrame()
        val r = SbcCh18Confinement.checkJoints(
            nodes = nodes, members = members, designs = jointDesigns(members, 140.0),
            transverse = listOf(JointTransverseBeams(nodeId = 2, count = 2, widthMm = 300.0)),
            isPartOfSfrs = true
        )
        val row = r.rows.single()
        assertTrue(row.reductionApplies)
        assertEquals(4, row.confinedSides)
        assertEquals(0.0096429, row.unreducedRatio, 1e-6)
        assertEquals(0.0048214, row.requiredRatio, 1e-6)
        assertEquals(150.0, row.maxSpacingMm, 1e-9)
        assertEquals(0.0052594, row.providedRatio, 1e-6)
        assertTrue(row.amountPasses)
        assertTrue(row.spacingPasses)
    }

    @Test
    fun aNarrowBeamRefusesTheReduction_andTheRowSaysWhy() {
        val (nodes, members) = jointFrame(beamWidth = 250.0)
        val r = SbcCh18Confinement.checkJoints(
            nodes = nodes, members = members, designs = jointDesigns(members, 140.0),
            transverse = listOf(JointTransverseBeams(nodeId = 2, count = 2, widthMm = 300.0)),
            isPartOfSfrs = true
        )
        val row = r.rows.single()
        assertFalse(row.reductionApplies)
        assertEquals(0.0096429, row.requiredRatio, 1e-6)
        assertEquals(100.0, row.maxSpacingMm, 1e-9)
        assertFalse(row.amountPasses)
        assertFalse(row.spacingPasses)
        assertTrue(row.reductionBasis.contains("narrower than three-quarters"))
    }

    @Test
    fun threeSides_neverQualifies() {
        val (nodes, members) = jointFrame()
        val r = SbcCh18Confinement.checkJoints(
            nodes = nodes, members = members, designs = jointDesigns(members, 100.0),
            transverse = listOf(JointTransverseBeams(nodeId = 2, count = 1, widthMm = 300.0)),
            isPartOfSfrs = true
        )
        val row = r.rows.single()
        assertEquals(3, row.confinedSides)
        assertFalse(row.reductionApplies)
        assertTrue(row.reductionBasis.contains("not framed on all four sides"))
    }

    @Test
    fun noOutOfPlaneBeamEntered_isNotDecidableAndIsNotAssumed() {
        val (nodes, members) = jointFrame()
        val r = SbcCh18Confinement.checkJoints(
            nodes = nodes, members = members, designs = jointDesigns(members, 100.0),
            transverse = emptyList(), isPartOfSfrs = true
        )
        val row = r.rows.single()
        assertFalse(row.reductionApplies)
        assertEquals(0.0096429, row.requiredRatio, 1e-6)
        assertTrue(row.reductionBasis.contains("cannot know"))
        assertTrue(row.notFormed.any { it.contains("hoops are the column's") })
    }

    @Test
    fun jointCheckIsRefusedWhenTheFrameIsNotPartOfTheSystem() {
        val (nodes, members) = jointFrame()
        val r = SbcCh18Confinement.checkJoints(
            nodes = nodes, members = members, designs = jointDesigns(members, 100.0),
            transverse = emptyList(), isPartOfSfrs = false
        )
        assertFalse(r.assessed)
        assertTrue(r.reason.contains("18.8.1.1"))
    }
}
