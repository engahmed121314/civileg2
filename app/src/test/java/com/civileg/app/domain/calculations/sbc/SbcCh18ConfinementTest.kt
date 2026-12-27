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
 *  - 8 bars place as 3 per face, so the largest perimeter gap is 140 mm and so = 100 + (350 - 140)/3 = 170, capped at
 *    150 mm (18.7.5.3(c)).
 *  - The spacing limit is the least of 400/4 = 100, 6 x 20 = 120 and 150, so 100 mm.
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
    fun thePerimeterGapIsTheLargestGapNotTheAverage() {
        val (_, d) = columnDesign(spacing = 75.0)
        assertEquals(140.0, SbcCh18Confinement.perimeterBarSpacing(d)!!, 1e-6)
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
}
