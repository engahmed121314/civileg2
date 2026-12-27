// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallResult
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * SBC 304-CR-18 18.10.2.1: the distributed ratios of a special or coupled wall shall be at least
 * 0.0025, except that if Vu does not exceed 0.083 Acv lambda sqrt(f'c) they may be reduced to the values in 11.6.
 *
 * The page applied the 0.0025 unconditionally, which is the strict side of a conditional the print gives in words.
 * The reduction is not a single number: 11.6 is conditional in turn, so below 0.5 phi Vc the minimum is Table
 * 11.6.1's row and above it 11.6.2's 0.0025, and the only band where the reduction changes the steel is below both.
 *
 * The wall is Lw 4000, h 300, fcu 30, lambda 1: Acv = 1.2e6 mm2, so 0.083 Acv sqrt(f'c) = 545.6 kN, and
 * 0.5 phi Vc = 0.5 x 0.75 x 0.17 x sqrt(30) x 300 x 3200 / 1000 = 335.2 kN.
 */
class Sbc18102ReductionTest {

    private fun wall(vu: Double, type: WallType = WallType.SPECIAL) = ShearWallInput(
        wallType = type,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 1,
        axialLoad = 500.0,
        shearForce = vu,
        bendingMoment = 500.0,
        fcu = 30.0,
        fy = 420.0,
        fyv = 420.0,
        clearCover = 25.0,
        clearHeight = 3000.0,
        shearDepth = 3200.0
    )

    private fun reductionLimit() = 0.083 * 4000.0 * 300.0 * sqrt(30.0) / 1000.0

    // 0.5 phi Vc with Vc = 0.17 sqrt(f'c) h d and phi 0.75, the arithmetic SbcWallMinMeshTest pins on the print.
    private fun halfPhiVc() = 0.5 * 0.75 * 0.17 * sqrt(30.0) * 300.0 * 3200.0 / 1000.0

    private fun webRows(r: ShearWallResult) =
        r.safetyChecks.filter { it.name.startsWith("Web reinforcement rho_") && it.name.contains("18.10.2.1") }

    @Test
    fun `the two thresholds are the printed numbers`() {
        assertEquals(545.5, reductionLimit(), 0.1)
        assertEquals(335.2, halfPhiVc(), 0.1)
    }

    @Test
    fun `below both thresholds a special wall takes the 11_6 table row and says so`() {
        val r = SBCShearWall().designWall(wall(200.0))

        val note = r.codeNotes.firstOrNull { it.contains("18.10.2.1 reduced") }
        assertTrue("the page must name the reduction it applied: ${r.codeNotes}", note != null)
        assertTrue("the note carries the 0.083 arithmetic: $note", note!!.contains("0.083 Acv lambda sqrt(f'c) = 545.5"))
        assertTrue("the note names the row that governs: $note", note.contains("Table 11.6.1's row governs"))

        val rows = webRows(r)
        val l = rows.firstOrNull { it.name.contains("rho_l >=") }
        val t = rows.firstOrNull { it.name.contains("rho_t >=") }
        assertTrue("rho_l is checked against the table row: ${rows.map { it.name }}", l != null && t != null)
        // Table 11.6.1, bars 16 mm or smaller at fy >= 420 MPa: 0.0012 longitudinal, 0.0020 transverse.
        assertEquals("rho_l limit is the row's 0.0012", 0.12, l!!.limit, 1e-9)
        assertEquals("rho_t limit is the row's 0.0020", 0.20, t!!.limit, 1e-9)
    }

    @Test
    fun `between the thresholds the reduction lands on 0_0025 and nothing moves`() {
        val r = SBCShearWall().designWall(wall(400.0))

        val note = r.codeNotes.firstOrNull { it.contains("18.10.2.1 reduced") }
        assertTrue("the reduction is permitted here: ${r.codeNotes}", note != null)
        assertTrue("and the note says it changed nothing: $note",
            note!!.contains("0.0025 of 11.6.2 and the ratio is unchanged"))
        assertFalse("no table row at this demand", r.codeNotes.any { it.contains("Table 11.6.1's row governs") })

        val rows = webRows(r)
        assertTrue("the single 0.0025 row stands: ${rows.map { it.name }}",
            rows.size == 1 && rows[0].name.contains(">= 0.0025"))
    }

    @Test
    fun `above the reduction limit a special wall keeps 0_0025 with no reduction note`() {
        val r = SBCShearWall().designWall(wall(700.0))

        assertFalse("18.10.2.1 permits no reduction above 545.6 kN: ${r.codeNotes}",
            r.codeNotes.any { it.contains("18.10.2.1 reduced") })
        val rows = webRows(r)
        assertTrue("the 0.0025 row stands: ${rows.map { it.name }}",
            rows.size == 1 && rows[0].name.contains(">= 0.0025"))
    }

    @Test
    fun `the reduction holds at 0_083 Acv lambda sqrt f'c exactly`() {
        val r = SBCShearWall().designWall(wall(reductionLimit()))
        assertTrue("18.10.2.1 says does not exceed, so equality is inside the reduction: ${r.codeNotes}",
            r.codeNotes.any { it.contains("18.10.2.1 reduced") })
    }

    @Test
    fun `either side of 0_5 phi Vc the reduction follows 11_6's own condition`() {
        // The exact-equality side of 11.6.1 against 11.6.2 is the subject of its own commit; this one takes the
        // branch as it stands and only pins that the reduction follows 11.6 rather than replacing it.
        val justUnder = SBCShearWall().designWall(wall(halfPhiVc() - 1.0))
        assertTrue("under the threshold the table's row governs: ${justUnder.codeNotes}",
            justUnder.codeNotes.any { it.contains("Table 11.6.1's row governs") })

        val justOver = SBCShearWall().designWall(wall(halfPhiVc() + 1.0))
        assertFalse("over it 11.6.2's 0.0025 is the 11.6 value: ${justOver.codeNotes}",
            justOver.codeNotes.any { it.contains("Table 11.6.1's row governs") })
        assertTrue("and the reduction still applies at 336 kN, under the 545.5 kN limit: ${justOver.codeNotes}",
            justOver.codeNotes.any { it.contains("18.10.2.1 reduced") })
        val rows = webRows(justOver)
        assertTrue(rows.size == 1 && rows[0].name.contains(">= 0.0025"))
    }

    @Test
    fun `a wall laid out at the permitted ratio draws no below-minimum row`() {
        val r = SBCShearWall().designWall(wall(200.0))
        val failing = webRows(r).filter { !it.isSafe }
        assertTrue("a wall at the ratio 18.10.2.1 permits must not read as under-strength: " +
            failing.map { "${it.name} ${it.value} < ${it.limit}" }, failing.isEmpty())
    }
}
