// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.BoltConnectionType
import com.civileg.app.domain.entities.BoltGrade
import com.civileg.app.domain.entities.BoltPattern
import com.civileg.app.domain.entities.ConnectionType
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.utils.ConnectionReportNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SBC bolted connection does not compute block shear (AISC J4.3). The check needs the gross and net shear
 * areas and the net tension area of the bolt group: a pitch along the line of bolts, an edge distance and a
 * gauge. ConnectionType.Bolted carries the diameter, grade, count, pattern and type only, and designConnection
 * is handed no geometry, so those areas cannot be formed.
 *
 * What the engine used to compute was one bolt's areas (Agv = lc*t, Ant = (lc - db/2)*t, Anv = (lc - db)*t at
 * lc = 3db). None of them contains the bolt count, so 199.8 kN at a 10 mm plate came out the same for 4 bolts
 * and for 10, and it governed every SBC connection this app designs. These vectors pin the replacement: a
 * capacity that moves with the bolt count, and the gap reported as a check that did not run.
 */
class SbcConnectionBlockShearGapTest {

    private val engine = SBCSteelDesignEngine()

    private fun bolted(count: Int) = ConnectionType.Bolted(
        boltDiameter = 20.0, boltGrade = BoltGrade.GRADE_8_8,
        numberOfBolts = count, boltPattern = BoltPattern.DOUBLE_ROW,
        connectionType = BoltConnectionType.BEARING
    )

    private fun design(count: Int, force: Double = 200.0) = engine.designConnection(
        connectionType = bolted(count), appliedForce = force,
        plateThickness = 10.0, grade = SteelGrade.A36, isSeismic = false
    )

    @Test
    fun `capacity moves with the bolt count instead of sitting at the single-bolt block shear value`() {
        // M20 Gr 8.8 (Fu 830), plate 10, A36: bolt shear 0.75*0.45*830*314.16/1000 = 84.82 kN per bolt governs.
        // A36 is the grade here because SBC 306 names no ECP grade, and no expected capacity moves with it:
        // Fub comes from the bolt grade, and the plate grade only enters bearing, which does not govern.
        val expected = mapOf(4 to 339.29, 6 to 508.94, 8 to 678.58, 10 to 848.23)
        expected.forEach { (count, capacity) ->
            val r = design(count)
            assertEquals("capacity at $count bolts", capacity, r.capacity, capacity * 0.005)
            assertTrue(
                "the single-bolt block shear ceiling must not come back at $count bolts: ${r.capacity}",
                r.capacity > 199.9
            )
        }
        assertTrue("more bolts must give more capacity", design(10).capacity > design(4).capacity)
    }

    @Test
    fun `an ECP grade is refused with the reason instead of a capacity`() {
        // SBC 306 names no grade table, so St 37 has no strength under it. The refusal is a result, not a throw:
        // the member path tries connection candidates in a loop.
        val r = engine.designConnection(
            connectionType = bolted(4), appliedForce = 200.0,
            plateThickness = 10.0, grade = SteelGrade.ST37, isSeismic = false
        )
        assertEquals("no capacity for a grade this code does not name", 0.0, r.capacity, 0.0)
        assertFalse("a refused connection is not a pass", r.isSafe)
        assertTrue("the reason names the ASTM route: " + r.warnings, r.warnings[0].contains("ASTM"))
        assertTrue("the English twin names it too: " + r.warningsEn, r.warningsEn[0].contains("ASTM"))
    }

    @Test
    fun `the block shear gap is reported as an unchecked check in both languages`() {
        val r = design(4)
        assertEquals("one check did not run", 1, r.uncheckedChecks.size)
        assertEquals("the English twin covers the list", r.uncheckedChecks.size, r.uncheckedChecksEn.size)
        assertTrue("the clause is named: " + r.uncheckedChecks, r.uncheckedChecks[0].contains("J4.3"))
        assertTrue("the reason is named: " + r.uncheckedChecksEn, r.uncheckedChecksEn[0].contains("no bolt pitch"))
        assertTrue(
            "the label precedes the reason: " + r.uncheckedChecksEn[0],
            r.uncheckedChecksEn[0].indexOf(':') > 0
        )
        assertEquals(
            "the label the pages print",
            "AISC J4.3 / SBC 306 block shear",
            ConnectionReportNotes.labels(r.uncheckedChecksEn)
        )
    }

    @Test
    fun `the verdict line names the check that did not run`() {
        val r = design(4)
        val gap = ConnectionReportNotes.englishGap(r.uncheckedChecksEn)
        val withGap = ConnectionReportNotes.verdict(
            r.capacity, r.appliedForce, r.isSafe, "SAFE", "CHECK FAILS",
            safeWithGapText = "SAFE ON THE CHECKS THAT RAN", gapText = gap
        )
        assertTrue(
            "a pass on the checks that ran is not printed as a pass: " + withGap,
            withGap.contains("SAFE ON THE CHECKS THAT RAN") &&
                withGap.contains("1 check did not run") &&
                withGap.contains("AISC J4.3 / SBC 306 block shear")
        )
        val complete = ConnectionReportNotes.verdict(r.capacity, r.appliedForce, r.isSafe, "SAFE", "CHECK FAILS")
        assertFalse("a complete result keeps the plain verdict: " + complete, complete.contains("did not run"))
        assertTrue("and still ends in its own verdict: " + complete, complete.endsWith("SAFE"))
        assertEquals("no gap, no sentence", "", ConnectionReportNotes.englishGap(emptyList()))
    }
}
