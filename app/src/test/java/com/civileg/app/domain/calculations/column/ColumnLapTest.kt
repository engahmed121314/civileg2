package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Column laps from the clause. SBC 304-CR-18 is ACI 318-14 clause for clause, so the SBC and ACI rows
 * are the same rule read off the SBC print. ECP holds the tension lap only.
 */
class ColumnLapTest {

    private fun sbc(
        branch: ColumnLap.Branch = ColumnLap.Branch.COMPRESSION,
        db: Double = 25.0, fy: Double = 420.0, fcu: Double = 30.0, ld: Double = 1000.0,
        tied: Boolean = true, tieArea: Boolean = false, smf: Boolean = false, cls: String = "B",
        spiral: Boolean = true
    ) = ColumnLap.design(
        DesignCode.SBC, branch, db, fy, fcu, ld, tied, tieArea, smf,
        spliceClass = cls, spiralMeets2573 = spiral
    )

    // ── Compression, 25.5.5.1 ──

    @Test
    fun `compression lap is 0_071 fy db above the 300 mm floor`() {
        // 0.071 x 420 x 25 = 745.5 mm
        val r = sbc()
        assertTrue(r.assessed)
        assertEquals(745.5, r.lengthMm, 0.1)
        assertEquals(ColumnLap.Branch.COMPRESSION, r.branch)
        assertTrue(r.clause.contains("25.5.5.1"))
    }

    @Test
    fun `compression lap below 21 MPa concrete is increased by one third`() {
        // 745.5 x 4/3 = 994.0 mm
        assertEquals(994.0, sbc(fcu = 20.0).lengthMm, 0.1)
    }

    @Test
    fun `the one third increase follows f_acute_c, not fcu`() {
        // The clause tests f'c, and f'c = 0.8 fcu is the app's conversion. fcu 25 gives f'c = 20 MPa,
        // below 21, so 745.5 x 4/3 = 994.0 mm; fcu 26.25 is exactly f'c = 21 MPa, so 745.5 mm.
        assertEquals(994.0, sbc(fcu = 25.0).lengthMm, 0.1)
        assertEquals(745.5, sbc(fcu = 26.25).lengthMm, 0.1)
    }

    @Test
    fun `the 300 mm floor governs a small bar at a low grade`() {
        // 0.071 x 280 x 10 = 198.8 mm, below the floor
        assertEquals(300.0, sbc(fy = 280.0, db = 10.0).lengthMm, 0.1)
    }

    @Test
    fun `above 420 MPa the compression lap is 0_13 fy minus 24`() {
        // (0.13 x 500 - 24) x 25 = 1025.0 mm
        assertEquals(1025.0, sbc(fy = 500.0).lengthMm, 0.1)
    }

    @Test
    fun `a spiral column takes 0_75 of the compression lap`() {
        // 745.5 x 0.75 = 559.1 mm
        assertEquals(559.1, sbc(tied = false).lengthMm, 0.1)
    }

    @Test
    fun `a tied column takes 0_83 only when the tie area has been checked`() {
        assertEquals(745.5, sbc(tieArea = false).lengthMm, 0.1)
        assertEquals(618.8, sbc(tieArea = true).lengthMm, 0.1)
    }

    // ── Tension, Table 25.5.2.1 ──

    @Test
    fun `tension lap is Class B, 1_3 ld`() {
        val r = sbc(branch = ColumnLap.Branch.TENSION)
        assertEquals(1300.0, r.lengthMm, 0.1)
        assertEquals("B", r.spliceClass)
        assertTrue(r.note.contains("100 %"))
    }

    @Test
    fun `tension lap is floored at 300 mm`() {
        assertEquals(300.0, sbc(branch = ColumnLap.Branch.TENSION, ld = 200.0).lengthMm, 0.1)
    }

    @Test
    fun `Class A tension lap is 1_0 ld and names the condition it was not given`() {
        val r = sbc(branch = ColumnLap.Branch.TENSION, cls = "A")
        assertEquals(1000.0, r.lengthMm, 0.1)
        assertEquals("A", r.spliceClass)
        assertTrue("the clause is the same table row either way", r.clause.contains("25.5.2.1"))
        assertTrue(
            "the note must name the two numbers Class A needs, not assert them",
            r.note.contains("neither number is entered")
        )
    }

    @Test
    fun `Class A keeps the 300 mm floor`() {
        assertEquals(300.0, sbc(branch = ColumnLap.Branch.TENSION, ld = 200.0, cls = "A").lengthMm, 0.1)
    }

    @Test
    fun `Class A on ECP is 1_0 lb, one implementation for both screens`() {
        val r = ColumnLap.design(
            DesignCode.ECP, ColumnLap.Branch.TENSION, 25.0, 420.0, 30.0, 1000.0, spliceClass = "A"
        )
        assertTrue(r.assessed)
        assertEquals(1000.0, r.lengthMm, 0.1)
        assertEquals("A", r.spliceClass)
        assertTrue(r.note.contains("neither number is entered"))
    }

    @Test
    fun `a spiral column takes no 0_75 until 25_7_3 is checked`() {
        assertEquals(559.1, sbc(tied = false).lengthMm, 0.1)
        assertEquals(745.5, sbc(tied = false, spiral = false).lengthMm, 0.1)
    }

    @Test
    fun `the caller's condition basis is the note`() {
        val r = ColumnLap.design(
            DesignCode.SBC, ColumnLap.Branch.TENSION, 25.0, 420.0, 30.0, 1000.0,
            spliceClass = "A", conditionBasis = "Class A: As provided / As required = 2.50 is not less than 2.0"
        )
        assertTrue(r.note.startsWith("Class A: As provided / As required = 2.50"))
    }

    @Test
    fun `a special moment frame column laps as tension and says where the lap may go`() {
        val r = sbc(branch = ColumnLap.Branch.TENSION, smf = true)
        assertEquals(1300.0, r.lengthMm, 0.1)
        assertTrue(r.clause.contains("18.7.4.3"))
        assertTrue(r.note.contains("centre half"))
    }

    // ── Refusals ──

    @Test
    fun `a bar larger than Dia 36 is refused with 25_5_1_1`() {
        val r = sbc(db = 40.0)
        assertFalse(r.assessed)
        assertEquals(0.0, r.lengthMm, 0.0)
        assertTrue(r.notAssessedReason.contains("25.5.1.1"))
        assertTrue(r.notAssessedReason.contains("Dia 36"))
    }

    @Test
    fun `an ECP compression lap is refused and says which source is missing`() {
        val r = ColumnLap.design(DesignCode.ECP, ColumnLap.Branch.COMPRESSION, 25.0, 420.0, 30.0, 1000.0)
        assertFalse(r.assessed)
        assertEquals(0.0, r.lengthMm, 0.0)
        assertTrue(r.notAssessedReason.contains("ECP 203-2025"))
        assertTrue(r.notAssessedReason.contains("not a development"))
        // The refusal must not borrow the SBC clause.
        assertFalse(r.notAssessedReason.contains("SBC"))
    }

    @Test
    fun `the ECP tension lap the app already cites is kept`() {
        val r = ColumnLap.design(DesignCode.ECP, ColumnLap.Branch.TENSION, 25.0, 420.0, 30.0, 1000.0)
        assertTrue(r.assessed)
        assertEquals(1300.0, r.lengthMm, 0.1)
        assertTrue(r.clause.contains("4-2-5-4-1"))
    }

    @Test
    fun `the development length and where it came from are printed in the note`() {
        val r = ColumnLap.design(
            DesignCode.SBC, ColumnLap.Branch.TENSION, 25.0, 420.0, 30.0, 1000.0,
            ldBasis = "SBC 25.4.2 with k=1.4"
        )
        assertTrue(r.note.contains("1000.0 mm from SBC 25.4.2 with k=1.4"))
    }

    @Test
    fun `ACI takes the same rule as SBC`() {
        val r = ColumnLap.design(DesignCode.ACI, ColumnLap.Branch.COMPRESSION, 25.0, 420.0, 30.0, 1000.0)
        assertEquals(745.5, r.lengthMm, 0.1)
    }
}
